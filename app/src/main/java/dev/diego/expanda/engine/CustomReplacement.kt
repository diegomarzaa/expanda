package dev.diego.expanda.engine

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.regex.Matcher
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * A user-made text action: typing [shortcut] replaces every [find] in the field with [replace].
 * With [regex] on, [find] is a Java regular expression and [replace] may use `$1` or `${name}`.
 */
data class CustomReplacement(
    val id: String = newId(),
    val name: String = "",
    val shortcut: String = "",
    val find: String = "",
    val replace: String = "",
    val regex: Boolean = false,
    val ignoreCase: Boolean = false,
    val enabled: Boolean = true,
    val scope: ActionScope = ActionScope.FIELD,
) {
    /** Name shown in lists: the user's name, or "find → replace" when it has none. */
    val displayName: String get() = name.trim().ifEmpty { summary }

    /** "find → replace" with spaces and empty text made visible. */
    val summary: String get() = "${visible(find)} → ${visible(replace)}"

    /** Error message for a broken pattern or replacement, or null when the rule can run. */
    fun validationError(): String? {
        if (find.isEmpty()) return "empty"
        if (!regex) return null
        val compiled = runCatching { compile() }
        compiled.exceptionOrNull()?.let { error ->
            return (error as? PatternSyntaxException)?.description ?: error.message
        }
        // A group reference such as "$9" would only fail once something matches.
        val groups = compiled.getOrThrow().matcher("").groupCount()
        val missing = GROUP_REFERENCE.findAll(replace).map { it.groupValues[1].toInt() }.firstOrNull { it > groups }
        return missing?.let { "No group $it" }
    }

    /** Applies the rule to [text]; null when the pattern is invalid or takes too long. */
    fun apply(text: String): String? = applyTo(text)

    internal fun applyTo(text: CharSequence): String? {
        if (find.isEmpty()) return text.toString()
        if (!regex) return text.toString().replace(find, replace, ignoreCase)
        val pattern = runCatching { compile() }.getOrNull() ?: return null
        return withTimeLimit { replaceAll(pattern.matcher(text)) }
    }

    private fun compile(): Pattern =
        Pattern.compile(find, if (ignoreCase) Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE else 0)

    private fun replaceAll(matcher: Matcher): String {
        val out = StringBuffer()
        while (matcher.find()) matcher.appendReplacement(out, replace)
        matcher.appendTail(out)
        return out.toString()
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("shortcut", shortcut)
        put("find", find)
        put("replace", replace)
        put("regex", regex)
        put("ignoreCase", ignoreCase)
        put("enabled", enabled)
        if (scope != ActionScope.FIELD) put("scope", scope.key)
    }

    companion object {
        const val ID_PREFIX = "custom_"
        private val GROUP_REFERENCE = Regex("""(?<!\\)\$(\d)""")

        fun newId(): String = ID_PREFIX + UUID.randomUUID().toString().take(8)

        fun fromJson(json: JSONObject, requirePrefix: Boolean = true): CustomReplacement? {
            val id = json.optString("id").takeIf { !requirePrefix || it.startsWith(ID_PREFIX) } ?: return null
            return CustomReplacement(
                id = id,
                name = json.optString("name"),
                shortcut = json.optString("shortcut").trim(),
                find = json.optString("find"),
                replace = json.optString("replace"),
                regex = json.optBoolean("regex"),
                ignoreCase = json.optBoolean("ignoreCase"),
                enabled = json.optBoolean("enabled", true),
                scope = ActionScope.of(json.optString("scope")),
            )
        }

        fun listToJson(items: List<CustomReplacement>): JSONArray = JSONArray().apply { items.forEach { put(it.toJson()) } }

        fun listFromJson(array: JSONArray?): List<CustomReplacement> {
            if (array == null) return emptyList()
            return (0 until array.length())
                .mapNotNull { array.optJSONObject(it)?.let(::fromJson) }
                .distinctBy { it.id }
        }

        /** First free ",r1", ",r2"… shortcut. */
        fun suggestShortcut(taken: Collection<String>): String =
            generateSequence(1) { it + 1 }.map { ",r$it" }.first { it !in taken }

        private fun visible(value: String): String = when {
            value.isEmpty() -> "∅"
            value.isBlank() -> "␣".repeat(value.length.coerceAtMost(3))
            else -> value.replace("\n", "⏎").take(24)
        }
    }
}

/**
 * Runs [block] on a short-lived daemon thread and gives up after the time budget, so a pattern
 * with catastrophic backtracking cannot freeze typing. Android runs java.util.regex in native ICU
 * code that cannot be interrupted, so the stuck thread is abandoned rather than stopped.
 */
private fun <T> withTimeLimit(block: () -> T): T? {
    val task = java.util.concurrent.FutureTask(block)
    Thread(task, "expanda-regex").apply { isDaemon = true }.start()
    return runCatching { task.get(REGEX_BUDGET_MS, java.util.concurrent.TimeUnit.MILLISECONDS) }
        .onFailure { task.cancel(true) }
        .getOrNull()
}

private const val REGEX_BUDGET_MS = 250L
