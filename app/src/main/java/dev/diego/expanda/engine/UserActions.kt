package dev.diego.expanda.engine

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Which part of the field a user action transforms when its shortcut is typed. */
enum class ActionScope(val key: String) {
    /** The whole field, as built-in actions do. */
    FIELD("field"),
    /** Only the line the caret is on. */
    LINE("line"),
    /** Everything before the caret. */
    BEFORE_CURSOR("before_cursor"),
    ;

    /** The [start, end) range of [text] this scope covers, with the caret at [cursor]. */
    fun range(text: String, cursor: Int): IntRange {
        val caret = cursor.coerceIn(0, text.length)
        return when (this) {
            FIELD -> 0 until text.length
            BEFORE_CURSOR -> 0 until caret
            LINE -> {
                val start = if (caret == 0) 0 else text.lastIndexOf('\n', caret - 1) + 1
                val newline = text.indexOf('\n', caret)
                start until (if (newline < 0) text.length else newline)
            }
        }
    }

    companion object {
        fun of(key: String?): ActionScope = entries.firstOrNull { it.key == key } ?: FIELD
    }
}

/**
 * A user JavaScript action. [code] defines `function transform(text, ctx)` and returns the new
 * text. It runs in an isolated sandbox with no network, files or Android APIs.
 */
data class UserScript(
    val id: String = newId(ID_PREFIX),
    val name: String = "",
    val shortcut: String = "",
    val code: String = TEMPLATE,
    val scope: ActionScope = ActionScope.FIELD,
    val enabled: Boolean = true,
    /** The test text last used in the editor, kept so the action shows what it does. */
    val sample: String = "",
) {
    val displayName: String get() = name.trim().ifEmpty { "Script" }

    fun isValid(): Boolean = name.isNotBlank() && code.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("shortcut", shortcut)
        put("code", code)
        put("scope", scope.key)
        put("enabled", enabled)
        if (sample.isNotEmpty()) put("sample", sample)
    }

    companion object {
        const val ID_PREFIX = "script_"
        const val TEMPLATE = "function transform(text, ctx) {\n  return text;\n}\n"

        fun fromJson(json: JSONObject): UserScript? {
            val id = json.optString("id").takeIf { it.startsWith(ID_PREFIX) } ?: return null
            return UserScript(
                id = id,
                name = json.optString("name"),
                shortcut = json.optString("shortcut").trim(),
                code = json.optString("code"),
                scope = ActionScope.of(json.optString("scope")),
                enabled = json.optBoolean("enabled", true),
                sample = json.optString("sample"),
            )
        }
    }
}

/**
 * A user action made of steps that run one after another. Each step is the id of a built-in
 * text transform, one of the user's replacements or one of their scripts. Chains cannot
 * contain chains, so they can never loop.
 */
data class ActionChain(
    val id: String = newId(ID_PREFIX),
    val name: String = "",
    val shortcut: String = "",
    val steps: List<String> = emptyList(),
    val scope: ActionScope = ActionScope.FIELD,
    val enabled: Boolean = true,
    /** The test text last used in the editor. */
    val sample: String = "",
) {
    val displayName: String get() = name.trim().ifEmpty { "…" }

    fun isValid(): Boolean = name.isNotBlank() && steps.isNotEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("shortcut", shortcut)
        put("steps", JSONArray(steps))
        put("scope", scope.key)
        put("enabled", enabled)
        if (sample.isNotEmpty()) put("sample", sample)
    }

    companion object {
        const val ID_PREFIX = "chain_"

        fun fromJson(json: JSONObject): ActionChain? {
            val id = json.optString("id").takeIf { it.startsWith(ID_PREFIX) } ?: return null
            val steps = json.optJSONArray("steps")
            return ActionChain(
                id = id,
                name = json.optString("name"),
                shortcut = json.optString("shortcut").trim(),
                steps = (0 until (steps?.length() ?: 0)).mapNotNull { steps?.optString(it)?.takeIf(String::isNotBlank) },
                scope = ActionScope.of(json.optString("scope")),
                enabled = json.optBoolean("enabled", true),
                sample = json.optString("sample"),
            )
        }

        /**
         * A step that is a find-and-replace rule written inside the chain itself, so a chain
         * can use a one-off rule without adding it to the user's replacements.
         */
        const val INLINE_RULE_PREFIX = "rule:"

        fun inlineRule(rule: CustomReplacement): String = INLINE_RULE_PREFIX + rule.copy(id = "inline", shortcut = "").toJson()

        fun parseInlineRule(step: String): CustomReplacement? = step.takeIf { it.startsWith(INLINE_RULE_PREFIX) }
            ?.let { runCatching { CustomReplacement.fromJson(JSONObject(it.removePrefix(INLINE_RULE_PREFIX)), requirePrefix = false) }.getOrNull() }
            ?.takeIf { it.validationError() == null }
    }
}

/** Everything the user made in the Actions tab: replacements, scripts and chains. */
data class UserActions(
    val replacements: List<CustomReplacement> = emptyList(),
    val scripts: List<UserScript> = emptyList(),
    val chains: List<ActionChain> = emptyList(),
) {
    val isEmpty: Boolean get() = replacements.isEmpty() && scripts.isEmpty() && chains.isEmpty()

    val shortcuts: List<String> get() = replacements.map { it.shortcut } + scripts.map { it.shortcut } + chains.map { it.shortcut }

    fun contains(id: String): Boolean = replacement(id) != null || script(id) != null || chain(id) != null
    fun replacement(id: String) = replacements.firstOrNull { it.id == id }
    fun script(id: String) = scripts.firstOrNull { it.id == id }
    fun chain(id: String) = chains.firstOrNull { it.id == id }

    fun scopeOf(id: String): ActionScope = replacement(id)?.scope ?: script(id)?.scope ?: chain(id)?.scope ?: ActionScope.FIELD

    /** Chains whose steps use [id], so deleting it can say what it breaks. */
    fun chainsUsing(id: String): List<ActionChain> = chains.filter { id in it.steps }

    /**
     * Only [ids] and what they need: a chain brings the replacements and scripts it uses.
     * This is what "Share" puts in the file.
     */
    fun subset(ids: Collection<String>): UserActions {
        val wanted = ids.toMutableSet()
        chains.filter { it.id in ids }.forEach { wanted += it.steps }
        return UserActions(
            replacements = replacements.filter { it.id in wanted },
            scripts = scripts.filter { it.id in wanted },
            chains = chains.filter { it.id in wanted },
        )
    }

    fun toShareJson(): JSONObject = JSONObject().apply {
        put("expanda", SHARE_KIND)
        put("version", SHARE_VERSION)
        if (replacements.isNotEmpty()) put("replacements", CustomReplacement.listToJson(replacements))
        if (scripts.isNotEmpty()) put("scripts", JSONArray().apply { scripts.forEach { put(it.toJson()) } })
        if (chains.isNotEmpty()) put("chains", JSONArray().apply { chains.forEach { put(it.toJson()) } })
    }

    /**
     * Adds [incoming] to these actions. Items identical to one already here are skipped; an id
     * that is taken by something different gets a new id, and chains follow the rename. An
     * imported action whose shortcut is already used comes in switched off.
     */
    fun merge(incoming: UserActions, otherShortcuts: Collection<String>): MergeResult {
        val renamed = mutableMapOf<String, String>()
        val taken = (otherShortcuts + shortcuts).toMutableSet()
        var added = 0
        var switchedOff = 0
        fun <T> admit(item: T, existing: T?, sameAs: (T) -> Boolean, shortcut: String, fresh: () -> String, copy: (T, String, Boolean) -> T): T? {
            if (existing != null && sameAs(existing)) return null
            val id = if (existing != null) fresh() else null
            val clash = shortcut in taken
            taken += shortcut
            added++
            if (clash) switchedOff++
            return copy(item, id ?: "", !clash)
        }
        val newReplacements = incoming.replacements.mapNotNull { rule ->
            admit(rule, replacement(rule.id), { it == rule }, rule.shortcut, { CustomReplacement.newId() }) { r, id, on ->
                if (id.isNotEmpty()) renamed[r.id] = id
                r.copy(id = id.ifEmpty { r.id }, enabled = r.enabled && on)
            }
        }
        val newScripts = incoming.scripts.mapNotNull { script ->
            admit(script, script(script.id), { it == script }, script.shortcut, { newId(UserScript.ID_PREFIX) }) { s, id, on ->
                if (id.isNotEmpty()) renamed[s.id] = id
                s.copy(id = id.ifEmpty { s.id }, enabled = s.enabled && on)
            }
        }
        val newChains = incoming.chains.mapNotNull { chain ->
            val remapped = chain.copy(steps = chain.steps.map { renamed[it] ?: it })
            admit(remapped, chain(chain.id), { it == remapped }, chain.shortcut, { newId(ActionChain.ID_PREFIX) }) { c, id, on ->
                c.copy(id = id.ifEmpty { c.id }, enabled = c.enabled && on)
            }
        }
        return MergeResult(
            actions = UserActions(replacements + newReplacements, scripts + newScripts, chains + newChains),
            added = added,
            switchedOff = switchedOff,
        )
    }

    data class MergeResult(val actions: UserActions, val added: Int, val switchedOff: Int)

    companion object {
        val EMPTY = UserActions()
        const val SHARE_KIND = "actions"
        const val SHARE_VERSION = 1
        const val FILE_EXTENSION = ".expanda-actions.json"

        /** True when [text] looks like a file made by [toShareJson]. */
        fun isShareFile(text: String): Boolean =
            text.trimStart().startsWith("{") && runCatching { JSONObject(text).optString("expanda") == SHARE_KIND }.getOrDefault(false)

        /** Reads a shared actions file; fails on anything that is not one. */
        fun fromShareJson(text: String): UserActions {
            val json = JSONObject(text)
            require(json.optString("expanda") == SHARE_KIND) { "Not an Expanda actions file" }
            require(json.optInt("version", 1) <= SHARE_VERSION) { "Made by a newer Expanda" }
            return UserActions(
                replacements = CustomReplacement.listFromJson(json.optJSONArray("replacements")),
                scripts = scriptsFromJson(json.optJSONArray("scripts")),
                chains = chainsFromJson(json.optJSONArray("chains")),
            )
        }

        fun scriptsToJson(items: List<UserScript>) = JSONArray().apply { items.forEach { put(it.toJson()) } }
        fun chainsToJson(items: List<ActionChain>) = JSONArray().apply { items.forEach { put(it.toJson()) } }

        fun scriptsFromJson(array: JSONArray?): List<UserScript> =
            (0 until (array?.length() ?: 0)).mapNotNull { array?.optJSONObject(it)?.let(UserScript::fromJson) }.distinctBy { it.id }

        fun chainsFromJson(array: JSONArray?): List<ActionChain> =
            (0 until (array?.length() ?: 0)).mapNotNull { array?.optJSONObject(it)?.let(ActionChain::fromJson) }.distinctBy { it.id }

        /** First free shortcut made of [prefix] and a number, such as ",j1". */
        fun suggestShortcut(prefix: String, taken: Collection<String>): String =
            generateSequence(1) { it + 1 }.map { "$prefix$it" }.first { it !in taken }
    }
}

internal fun newId(prefix: String): String = prefix + UUID.randomUUID().toString().take(8)

/** What a script sees besides the text. */
data class ScriptContext(val scope: ActionScope, val locale: String)

/** Why a script did not produce text. */
class ScriptException(val kind: Kind, message: String, val line: Int? = null) : Exception(message) {
    enum class Kind { ERROR, TIMEOUT, UNAVAILABLE }
}

/** Runs user JavaScript. The Android implementation uses an isolated sandbox. */
fun interface ScriptRunner {
    /** The script's result, or a failure carrying a [ScriptException]. */
    suspend fun run(code: String, input: String, context: ScriptContext): Result<String>
}

/** One step of a [TransformPlan]. */
sealed interface TransformStep {
    class Native(val transform: (String) -> String?) : TransformStep
    class Script(val code: String) : TransformStep
}

/** The result of running a [TransformPlan], or which step failed and why. */
sealed interface TransformResult {
    data class Done(val text: String) : TransformResult
    data class Failed(val stepIndex: Int, val error: ScriptException?) : TransformResult
}

/** The text transform a user action runs, step by step. */
class TransformPlan(val steps: List<TransformStep>, val scope: ActionScope = ActionScope.FIELD) {
    /** Scripts run in another process, so a plan with one must run asynchronously. */
    val isAsync: Boolean get() = steps.any { it is TransformStep.Script }

    /** Runs a plan without scripts right away; null when a step fails or the plan is async. */
    fun runNow(text: String): String? {
        if (isAsync) return null
        return steps.fold(text as String?) { acc, step -> acc?.let { (step as TransformStep.Native).transform(it) } }
    }

    /** Runs every step and reports each intermediate text, for previews. */
    suspend fun trace(text: String, runner: ScriptRunner?, locale: String): List<TransformResult> {
        val results = mutableListOf<TransformResult>()
        var current = text
        for ((index, step) in steps.withIndex()) {
            val next = when (step) {
                is TransformStep.Native -> step.transform(current)?.let { Result.success(it) }
                    ?: Result.failure(ScriptException(ScriptException.Kind.ERROR, "step failed"))
                is TransformStep.Script -> runner?.run(step.code, current, ScriptContext(scope, locale))
                    ?: Result.failure(ScriptException(ScriptException.Kind.UNAVAILABLE, "no script runner"))
            }
            val value = next.getOrNull()
            if (value == null) {
                results += TransformResult.Failed(index, next.exceptionOrNull() as? ScriptException)
                return results
            }
            current = value
            results += TransformResult.Done(current)
        }
        return results
    }

    suspend fun run(text: String, runner: ScriptRunner?, locale: String): TransformResult =
        if (steps.isEmpty()) TransformResult.Done(text) else trace(text, runner, locale).last()
}

/**
 * A user action whose plan contains a script. The shortcut is already removed from
 * [baseText]; the service runs [plan] on [range] and merges the result into whatever the field
 * holds by then.
 */
data class DeferredTransform(
    val baseText: String,
    val baseCursor: Int,
    val range: IntRange,
    val plan: TransformPlan,
)
