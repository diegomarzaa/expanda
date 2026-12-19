package dev.diego.expanda.service

import android.text.InputType
import dev.diego.expanda.data.AppSettings
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.TriggerActivation
import dev.diego.expanda.data.referencedVariableNames
import dev.diego.expanda.engine.ActionContext
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.engine.ActionOutcome
import dev.diego.expanda.engine.ExpansionEngine
import dev.diego.expanda.engine.ExpansionMatch
import dev.diego.expanda.engine.MatchIndex
import dev.diego.expanda.engine.RenderedTemplate
import dev.diego.expanda.engine.TemplateRenderer
import dev.diego.expanda.engine.TriggerDiagnosticCandidate
import java.util.Locale

data class ExpansionDiagnosis(
    val isSensitiveField: Boolean,
    val blockedReason: String?,
    val matchedTrigger: String?,
    val matchedSnippetId: Long?,
    val delimiterNote: String,
    val appScopeNote: String,
    val variablesNote: List<String>,
    val replacementStrategy: String,
    val previewOutput: String?,
    val candidates: List<TriggerDiagnosticCandidate>,
)

/**
 * Pure coordination layer shared by [ExpansionAccessibilityService], the Diagnostic Playground
 * (`TestScreen`), and contract unit tests. Holds a lazily rebuilt O(L_max) [MatchIndex],
 * accurate Android `InputType` password detection, and lazy `#6` clipboard resolution checks.
 */
class ExpansionCoordinator(
    val engine: ExpansionEngine = ExpansionEngine(),
    val actionEngine: ActionEngine = ActionEngine(),
    private val counterProvider: ((key: String, start: Long, step: Long) -> Long)? = null,
    private val contactResolver: (key: String) -> String? = { null },
    private val pluginVariableResolver: (pluginId: String, key: String, paramsJson: String) -> String? = { _, _, _ -> null },
) {
    @Volatile private var cachedMatchesRef: List<TextMatch>? = null
    @Volatile private var cachedIndex: MatchIndex = MatchIndex(emptyList())

    fun indexFor(matches: List<TextMatch>): MatchIndex {
        if (cachedMatchesRef === matches) return cachedIndex
        synchronized(this) {
            if (cachedMatchesRef === matches) return cachedIndex
            return MatchIndex(matches).also { built ->
                cachedIndex = built
                cachedMatchesRef = matches
            }
        }
    }

    /**
     * Class-aware Android password field check.
     * Prevents URL (`TYPE_TEXT_VARIATION_URI`), Date (`TYPE_DATETIME_VARIATION_DATE`), and Email
     * fields from colliding with `TYPE_NUMBER_VARIATION_PASSWORD` (`0x10`).
     */
    fun isPasswordField(inputType: Int, nodeIsPassword: Boolean = false): Boolean {
        if (nodeIsPassword) return true
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputClass) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun findMatches(
        text: String,
        cursor: Int,
        matches: List<TextMatch>,
        packageName: String,
        settings: AppSettings,
    ): List<ExpansionMatch> {
        if (!settings.expansionEnabled || settings.isPaused) return emptyList()
        if (packageName.isNotBlank() && packageName in settings.globallyExcludedPackages) return emptyList()
        val index = indexFor(matches)
        return engine.findMatchesAtCursor(
            text = text,
            cursor = cursor,
            index = index,
            packageName = packageName,
            globallyExcludedPackages = settings.globallyExcludedPackages,
        )
    }

    /**
     * Returns true ONLY when rendering [match] (or any nested `type: match` reachable from it)
     * actually evaluates a `type == "clipboard"` variable (#6 lazy clipboard optimization).
     */
    fun requiresClipboard(
        match: TextMatch,
        allMatches: List<TextMatch>,
        globalVariables: List<TemplateVariable>,
    ): Boolean = usesClipboardRecursive(match, allMatches, globalVariables, mutableSetOf(), depth = 0)

    private fun usesClipboardRecursive(
        match: TextMatch,
        allMatches: List<TextMatch>,
        globalVariables: List<TemplateVariable>,
        visitedTriggers: MutableSet<String>,
        depth: Int,
    ): Boolean {
        if (depth > 8) return false
        val scopedVars = (match.vars + globalVariables).distinctBy(TemplateVariable::name)
        val referencedNames = match.replacements.flatMapTo(mutableSetOf()) { referencedVariableNames(it) }
        val activeVars = scopedVars.filter { it.name in referencedNames || it.name in scopedVars.flatMap { v -> v.dependsOn } }

        for (variable in activeVars) {
            val type = variable.type.lowercase(Locale.ROOT)
            if (type == "clipboard") return true
            if (type == "match") {
                val nestedTrigger = extractMatchVarTrigger(variable.paramsJson) ?: continue
                if (visitedTriggers.add(nestedTrigger.lowercase(Locale.ROOT))) {
                    val nested = allMatches.firstOrNull {
                        it.runsOnAndroid && it.triggers.any { t -> t.pattern.equals(nestedTrigger, ignoreCase = true) }
                    }
                    if (nested != null && usesClipboardRecursive(nested, allMatches, globalVariables, visitedTriggers, depth + 1)) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun extractMatchVarTrigger(paramsJson: String): String? = runCatching {
        val obj = org.json.JSONObject(paramsJson)
        obj.optString("trigger")
            .ifBlank { obj.optString("match") }
            .ifBlank { obj.optString("name") }
            .takeIf(String::isNotBlank)
    }.getOrNull()

    fun executeAction(
        text: String,
        cursor: Int,
        enabledActionIds: Set<String>,
        shortcutOverrides: Map<String, String>,
        clipboardReader: () -> String,
        user: dev.diego.expanda.engine.UserActions = dev.diego.expanda.engine.UserActions.EMPTY,
    ): ActionOutcome? {
        if (enabledActionIds.isEmpty() && user.isEmpty) return null
        return actionEngine.execute(
            context = ActionContext(text = text, cursor = cursor, clipboard = clipboardReader()),
            enabledActionIds = enabledActionIds,
            shortcutOverrides = shortcutOverrides,
            user = user,
        )
    }

    fun renderMatch(
        expansion: ExpansionMatch,
        allMatches: List<TextMatch>,
        settings: AppSettings,
        clipboardProvider: () -> String,
        manualIndex: Int? = null,
    ): RenderedTemplate {
        val usesClipboard = requiresClipboard(expansion.match, allMatches, settings.globalVariables)
        var resolvedClipboard: String? = null
        val lazyClipboard = {
            if (!usesClipboard) {
                ""
            } else {
                resolvedClipboard ?: clipboardProvider().also { resolvedClipboard = it }
            }
        }
        return TemplateRenderer(
            clipboard = lazyClipboard,
            matchResolver = { trigger ->
                allMatches.firstOrNull { nested ->
                    nested.runsOnAndroid && nested.triggers.any {
                        it.pattern.equals(trigger, ignoreCase = true)
                    }
                }
            },
            counterProvider = counterProvider,
            contactResolver = contactResolver,
            pluginVariableResolver = pluginVariableResolver,
        ).render(
            match = expansion.match,
            expansionMatch = expansion,
            manualIndex = manualIndex,
            globalVariables = settings.globalVariables,
        )
    }

    fun diagnose(
        text: String,
        cursor: Int,
        packageName: String,
        inputType: Int,
        nodeIsPassword: Boolean,
        settings: AppSettings,
        matches: List<TextMatch>,
        isNativeEditor: Boolean = true,
        supportsAccessibilityIme: Boolean = false,
        clipboardPreview: String = "[clipboard]",
    ): ExpansionDiagnosis {
        val sensitive = isPasswordField(inputType, nodeIsPassword)
        val effectivePkg = packageName.takeIf(String::isNotBlank)
        val strategy = when {
            sensitive -> "Blocked (Password input field)"
            isNativeEditor -> "Direct ACTION_SET_TEXT (paste fallback if rejected)"
            supportsAccessibilityIme -> "ACTION_PASTE -> API 34+ Accessibility IME commitText -> ACTION_SET_TEXT"
            else -> "ACTION_PASTE -> ACTION_SET_TEXT fallback"
        }

        if (sensitive) {
            return ExpansionDiagnosis(
                isSensitiveField = true,
                blockedReason = "Expanda never expands or logs inside password fields.",
                matchedTrigger = null,
                matchedSnippetId = null,
                delimiterNote = "Skipped on password fields",
                appScopeNote = "Protected input field",
                variablesNote = emptyList(),
                replacementStrategy = strategy,
                previewOutput = null,
                candidates = emptyList(),
            )
        }
        if (!settings.expansionEnabled) {
            return ExpansionDiagnosis(
                isSensitiveField = false,
                blockedReason = "Global expansion toggle is OFF in Settings.",
                matchedTrigger = null,
                matchedSnippetId = null,
                delimiterNote = "Service idle",
                appScopeNote = effectivePkg ?: "Any app",
                variablesNote = emptyList(),
                replacementStrategy = strategy,
                previewOutput = null,
                candidates = emptyList(),
            )
        }
        if (settings.isPaused) {
            return ExpansionDiagnosis(
                isSensitiveField = false,
                blockedReason = "Expansion is currently paused.",
                matchedTrigger = null,
                matchedSnippetId = null,
                delimiterNote = "Paused",
                appScopeNote = effectivePkg ?: "Any app",
                variablesNote = emptyList(),
                replacementStrategy = strategy,
                previewOutput = null,
                candidates = emptyList(),
            )
        }
        if (effectivePkg != null && effectivePkg in settings.globallyExcludedPackages) {
            return ExpansionDiagnosis(
                isSensitiveField = false,
                blockedReason = "App '$effectivePkg' is globally excluded.",
                matchedTrigger = null,
                matchedSnippetId = null,
                delimiterNote = "Excluded globally",
                appScopeNote = "Blocked by global exclusion for $effectivePkg",
                variablesNote = emptyList(),
                replacementStrategy = strategy,
                previewOutput = null,
                candidates = emptyList(),
            )
        }

        val index = indexFor(matches)
        val candidates = index.diagnose(
            text = text,
            cursor = cursor,
            packageName = effectivePkg,
            globallyExcludedPackages = settings.globallyExcludedPackages,
            allMatches = matches,
        )
        val hits = findMatches(text, cursor, matches, packageName, settings)
        val winner = hits.firstOrNull()
        val winnerScope = when {
            winner == null -> "Checking against ${effectivePkg ?: "test app"}"
            winner.match.includedPackages.isNotEmpty() ->
                "Allowed by only_apps (${winner.match.includedPackages.joinToString()})"
            winner.match.excludedPackages.isNotEmpty() ->
                "Allowed (not in excluded_apps: ${winner.match.excludedPackages.joinToString()})"
            else -> "Allowed in all apps"
        }
        val delimiterDesc = when {
            winner == null -> "No trigger completed at cursor"
            winner.match.options.activation == TriggerActivation.IMMEDIATE -> "Immediate activation (no delimiter needed)"
            else -> "Delimiter '${winner.trailingDelimiter}' satisfied trigger"
        }

        var renderedPreview: String? = null
        val varsNote = mutableListOf<String>()
        var blockReason: String? = null

        if (winner != null) {
            val rendered = renderMatch(
                expansion = winner,
                allMatches = matches,
                settings = settings,
                clipboardProvider = { clipboardPreview },
            )
            winner.match.vars.forEach { v ->
                varsNote += "${v.name} (${v.type})"
            }
            if (rendered.unresolvedTokens.isNotEmpty()) {
                blockReason = "Blocked due to unresolved tokens: ${rendered.unresolvedTokens.joinToString()}"
                varsNote += "Unresolved: ${rendered.unresolvedTokens.joinToString()}"
            } else {
                val applied = engine.applyMatch(text, winner, rendered)
                renderedPreview = applied.text
            }
        } else {
            blockReason = candidates.firstOrNull { it.failureReason != null }?.failureReason
                ?: "No active snippet matches text ending before cursor."
        }

        return ExpansionDiagnosis(
            isSensitiveField = false,
            blockedReason = blockReason,
            matchedTrigger = winner?.matchedText,
            matchedSnippetId = winner?.match?.id,
            delimiterNote = delimiterDesc,
            appScopeNote = winnerScope,
            variablesNote = varsNote,
            replacementStrategy = strategy,
            previewOutput = renderedPreview,
            candidates = candidates,
        )
    }
}
