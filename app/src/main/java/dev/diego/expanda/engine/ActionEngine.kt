package dev.diego.expanda.engine

import androidx.annotation.StringRes
import dev.diego.expanda.R
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import java.util.UUID

enum class ActionCategory { CUSTOM, NUMBER, TEXT, SELECTION, DELETION, CURSOR, CLIPBOARD, ANDROID, EXPANDA }

/**
 * A small, verifiable demo of an action shown in the catalog and checked by tests.
 * [input] is the text before the shortcut; "|" marks where the shortcut is typed.
 * [output] is what [ActionEngine.preview] prints after running the action.
 * Selections are shown as "[...]" and the caret of cursor actions as "|".
 */
data class ActionExample(
    val input: String,
    val output: String,
    val clipboard: String = "",
)

data class ActionDefinition(
    val id: String,
    val shortcut: String,
    @param:StringRes val titleRes: Int,
    val category: ActionCategory,
    @param:StringRes val descriptionRes: Int,
    val example: ActionExample,
    val enabledByDefault: Boolean = false,
    /** Can run from Android's PROCESS_TEXT menu with only the selected text. */
    val supportsSelectedText: Boolean = false,
    /** Title written by the user (custom replacements); built-in actions use [titleRes]. */
    val label: String? = null,
)

data class ActionContext(
    val text: String,
    val cursor: Int,
    val selectionStart: Int = cursor,
    val selectionEnd: Int = cursor,
    val clipboard: String = "",
    /** The user's per-action choices, keyed by [ActionOption.key]. */
    val options: Map<String, String> = emptyMap(),
)

/** A setting of one action, chosen from a short list (for example the JSON indent). */
data class ActionOption(
    val key: String,
    @param:StringRes val titleRes: Int,
    val choices: List<String>,
    val default: String,
) {
    fun valueIn(options: Map<String, String>): String = options[key]?.takeIf { it in choices } ?: default
}

sealed interface ActionRequest {
    data class Copy(val text: String) : ActionRequest
    data class Share(val text: String) : ActionRequest
    data object ToggleSuggestions : ActionRequest
    data object OpenNewSnippet : ActionRequest
    data object OpenClipboardPicker : ActionRequest
    data object OpenCommandPalette : ActionRequest
    data object OpenQuickCapture : ActionRequest
}

data class ActionOutcome(
    val definition: ActionDefinition,
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
    val request: ActionRequest? = null,
    /** Set when the action runs a script: the service finishes it once the script returns. */
    val deferred: DeferredTransform? = null,
)

/** Executes opt-in typing actions without depending on Android UI classes. */
class ActionEngine {
    /**
     * Same as [processSelectedText], also running the user's actions. Null for actions that run
     * a script: use [planFor] and run the plan asynchronously.
     */
    fun processSelectedText(
        actionId: String,
        text: String,
        user: UserActions,
        options: Map<String, String> = emptyMap(),
    ): String? = if (user.contains(actionId)) planFor(actionId, user, options)?.runNow(text)
    else processSelectedText(actionId, text, options)

    /** Runs the same pure transformation used by typing actions on an Android text selection. */
    fun processSelectedText(actionId: String, text: String, options: Map<String, String> = emptyMap()): String? {
        // The user's own JavaScript version runs asynchronously, through planFor.
        if (builtInScript(actionId, options) != null) return null
        return builtInRule(actionId, options)?.apply(text) ?: processBuiltIn(actionId, text, options)
    }

    private fun processBuiltIn(actionId: String, text: String, options: Map<String, String>): String? = when (actionId) {
        "math_replace" -> calculate(text, append = false)
        "math_append" -> calculate(text, append = true)
        "number_space" -> formatNumbers(text, ' ', ',')
        "number_period" -> formatNumbers(text, '.', ',')
        "number_comma" -> formatNumbers(text, ',', '.')
        "remove_diacritics" -> removeDiacritics(text)
        "uppercase" -> text.uppercase(Locale.getDefault())
        "lowercase" -> text.lowercase(Locale.getDefault())
        "sentence_case" -> sentenceCase(text)
        "title_case" -> titleCase(text)
        "uuid" -> UUID.randomUUID().toString()
        "url_decode" -> decodeUrl(text)
        "url_encode" -> encodeUrl(text)
        "base64_encode" -> Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
        "base64_decode" -> decodeBase64(text)
        "sort_lines" -> text.lines().sortedWith(String.CASE_INSENSITIVE_ORDER).joinToString("\n")
        "unique_lines" -> text.lines().distinct().joinToString("\n")
        "reverse_lines" -> text.lines().reversed().joinToString("\n")
        "json_pretty" -> formatJson(text, JSON_INDENT.valueIn(options))
        "slugify" -> slugify(text)
        "word_count" -> countWordsAndChars(text)
        else -> null
    }

    fun execute(
        context: ActionContext,
        enabledActionIds: Set<String> = definitions.mapTo(linkedSetOf()) { it.id },
        shortcutOverrides: Map<String, String> = emptyMap(),
        user: UserActions = UserActions.EMPTY,
    ): ActionOutcome? {
        if (context.cursor !in 0..context.text.length) return null
        val definition = activeDefinitions(enabledActionIds, shortcutOverrides, user)
            .filter { it.shortcut.isNotEmpty() }
            .sortedByDescending { it.shortcut.length }
            .firstOrNull {
                val start = context.cursor - it.shortcut.length
                start >= 0 && context.text.regionMatches(start, it.shortcut, 0, it.shortcut.length)
            }
            ?: return null
        val commandStart = context.cursor - definition.shortcut.length
        if (commandStart < 0) return null
        val withoutCommand = context.text.removeRange(commandStart, context.cursor)
        val baseCursor = commandStart.coerceIn(0, withoutCommand.length)

        fun outcome(
            text: String = withoutCommand,
            start: Int = baseCursor.coerceIn(0, text.length),
            end: Int = start,
            request: ActionRequest? = null,
        ) = ActionOutcome(definition, text, start.coerceIn(0, text.length), end.coerceIn(0, text.length), request)

        fun replaceAll(transform: (String) -> String): ActionOutcome {
            val transformed = transform(withoutCommand)
            val transformedPrefix = transform(withoutCommand.substring(0, baseCursor))
            return outcome(transformed, transformedPrefix.length)
        }

        if (user.contains(definition.id) || builtInScript(definition.id, context.options) != null) {
            val plan = planFor(definition.id, user, context.options) ?: return null
            val range = plan.scope.range(withoutCommand, baseCursor)
            if (plan.isAsync) {
                return outcome().copy(deferred = DeferredTransform(withoutCommand, baseCursor, range, plan))
            }
            val segment = withoutCommand.substring(range.first, range.last + 1)
            val transformed = plan.runNow(segment) ?: return null
            // The caret keeps its place: transform what was before it too and measure that.
            val caretInSegment = (baseCursor - range.first).coerceIn(0, segment.length)
            val prefix = if (caretInSegment == segment.length) transformed
            else plan.runNow(segment.substring(0, caretInSegment)) ?: segment.substring(0, caretInSegment)
            val text = withoutCommand.replaceRange(range.first, range.last + 1, transformed)
            return outcome(text, range.first + prefix.length.coerceAtMost(transformed.length))
        }

        return when (definition.id) {
            "math_replace", "math_append" -> {
                val beforeCursor = withoutCommand.substring(0, baseCursor)
                val afterCursor = withoutCommand.substring(baseCursor)
                val calculatedPrefix = processSelectedText(definition.id, beforeCursor) ?: return null
                outcome(calculatedPrefix + afterCursor, calculatedPrefix.length)
            }
            in BUILT_IN_RULES.keys -> {
                val rule = builtInRule(definition.id, context.options) ?: return null
                val transformed = rule.apply(withoutCommand) ?: return null
                val prefix = rule.apply(withoutCommand.substring(0, baseCursor)) ?: withoutCommand.substring(0, baseCursor)
                outcome(transformed, prefix.length.coerceAtMost(transformed.length))
            }
            "number_space", "number_period", "number_comma", "remove_diacritics",
            "uppercase", "lowercase", "sentence_case", "title_case",
            "url_decode", "url_encode",
            "base64_encode", "base64_decode", "sort_lines", "unique_lines",
            "reverse_lines", "json_pretty", "slugify", "word_count" ->
                replaceAll { processSelectedText(definition.id, it, context.options) ?: it }
            "select_all" -> outcome(start = 0, end = withoutCommand.length)
            "select_before" -> outcome(start = 0, end = baseCursor)
            "select_after" -> outcome(start = baseCursor, end = withoutCommand.length)
            "delete_all" -> outcome("", 0)
            "delete_before" -> outcome(withoutCommand.substring(baseCursor), 0)
            "delete_after" -> {
                val text = withoutCommand.substring(0, baseCursor)
                outcome(text, text.length)
            }
            "uuid" -> processSelectedText(definition.id, withoutCommand)
                ?.let { outcome(it, it.length) }
            "cursor_start" -> outcome(start = 0)
            "cursor_end" -> outcome(start = withoutCommand.length)
            "copy_all" -> outcome(request = ActionRequest.Copy(withoutCommand))
            "copy_before" -> outcome(request = ActionRequest.Copy(withoutCommand.substring(0, baseCursor)))
            "copy_after" -> outcome(request = ActionRequest.Copy(withoutCommand.substring(baseCursor)))
            "paste" -> {
                val text = withoutCommand.replaceRange(baseCursor, baseCursor, context.clipboard)
                outcome(text, baseCursor + context.clipboard.length)
            }
            "clipboard_history" -> outcome(request = ActionRequest.OpenClipboardPicker)
            "paste_numbers" -> {
                val pasted = context.clipboard.filter(Char::isDigit)
                val text = withoutCommand.replaceRange(baseCursor, baseCursor, pasted)
                outcome(text, baseCursor + pasted.length)
            }
            "cut_all" -> outcome("", 0, request = ActionRequest.Copy(withoutCommand))
            "cut_before" -> {
                val copied = withoutCommand.substring(0, baseCursor)
                val text = withoutCommand.substring(baseCursor)
                outcome(text, 0, request = ActionRequest.Copy(copied))
            }
            "cut_after" -> {
                val copied = withoutCommand.substring(baseCursor)
                val text = withoutCommand.substring(0, baseCursor)
                outcome(text, text.length, request = ActionRequest.Copy(copied))
            }
            "share" -> outcome(request = ActionRequest.Share(withoutCommand))
            "toggle_suggestions" -> outcome(request = ActionRequest.ToggleSuggestions)
            "new_snippet" -> outcome(request = ActionRequest.OpenNewSnippet)
            else -> null
        }
    }

    private fun calculate(text: String, append: Boolean): String? {
        val match = MATH_AT_END.find(text) ?: return null
        val expression = match.value.trim()
        val value = MathEvaluator.evaluateDecimal(expression).getOrNull() ?: return null
        val formatted = formatResult(value)
        val leadingWhitespace = match.value.takeWhile(Char::isWhitespace)
        return if (append) "$text = $formatted"
        else text.replaceRange(match.range, leadingWhitespace + formatted)
    }

    private fun formatNumbers(source: String, grouping: Char, decimal: Char): String =
        NUMBER.replace(source) { match ->
            parseFlexibleNumber(match.value)?.let { number ->
                val plain = number.stripTrailingZeros().toPlainString()
                val parts = plain.split('.', limit = 2)
                val sign = if (parts[0].startsWith('-')) "-" else ""
                val digits = parts[0].removePrefix("-")
                val grouped = digits.reversed().chunked(3).joinToString(grouping.toString()).reversed()
                sign + grouped + parts.getOrNull(1)?.let { "$decimal$it" }.orEmpty()
            } ?: match.value
        }

    internal fun parseFlexibleNumber(raw: String): BigDecimal? = runCatching {
        val commaCount = raw.count { it == ',' }
        val dotCount = raw.count { it == '.' }
        val lastComma = raw.lastIndexOf(',')
        val lastDot = raw.lastIndexOf('.')

        // A single separator is the decimal mark, except a lone US thousands group like "1,234".
        // Repeated identical separators are always thousands grouping.
        val decimalIndex: Int? = when {
            commaCount > 0 && dotCount > 0 -> maxOf(lastComma, lastDot)
            commaCount > 1 || dotCount > 1 -> null
            commaCount == 1 -> {
                val fracDigits = raw.length - lastComma - 1
                val integerDigits = raw.substring(0, lastComma).count(Char::isDigit)
                if (fracDigits == 3 && integerDigits in 1..3 && US_THOUSANDS_COMMA.matches(raw)) null else lastComma
            }
            dotCount == 1 -> lastDot
            else -> null
        }

        val normalized = buildString {
            raw.forEachIndexed { index, char ->
                when {
                    char.isDigit() || (char == '-' && index == 0) -> append(char)
                    index == decimalIndex -> append('.')
                }
            }
        }
        BigDecimal(normalized).setScale(12, RoundingMode.HALF_UP).stripTrailingZeros()
    }.getOrNull()

    companion object {
        val definitions: List<ActionDefinition> = listOf(
            action("math_append", ",==", ActionCategory.NUMBER,
                R.string.act_title_math_append, R.string.act_desc_math_append,
                example = "2+3|", output = "2+3 = 5", selectedText = true),
            action("math_replace", "==", ActionCategory.NUMBER,
                R.string.act_title_math_replace, R.string.act_desc_math_replace,
                example = "2+3*4|", output = "14", selectedText = true),
            action("number_space", ",nfs", ActionCategory.NUMBER,
                R.string.act_title_number_space, R.string.act_desc_number_space,
                example = "12345.67|", output = "12 345,67", selectedText = true),
            action("number_period", ",nfp", ActionCategory.NUMBER,
                R.string.act_title_number_period, R.string.act_desc_number_period,
                example = "12345.67|", output = "12.345,67", selectedText = true),
            action("number_comma", ",nfc", ActionCategory.NUMBER,
                R.string.act_title_number_comma, R.string.act_desc_number_comma,
                example = "12345.67|", output = "12,345.67", selectedText = true),
            action("remove_diacritics", ",rd", ActionCategory.TEXT,
                R.string.act_title_remove_diacritics, R.string.act_desc_remove_diacritics,
                example = "Árbol ñandú|", output = "Arbol nandu", selectedText = true),
            action("uppercase", ",uu", ActionCategory.TEXT,
                R.string.act_title_uppercase, R.string.act_desc_uppercase,
                example = "hola mundo|", output = "HOLA MUNDO", selectedText = true),
            action("lowercase", ",ll", ActionCategory.TEXT,
                R.string.act_title_lowercase, R.string.act_desc_lowercase,
                example = "Hola MUNDO|", output = "hola mundo", selectedText = true),
            action("sentence_case", ",ss", ActionCategory.TEXT,
                R.string.act_title_sentence_case, R.string.act_desc_sentence_case,
                example = "Hello Hello. Bye|", output = "Hello hello. Bye", selectedText = true),
            action("title_case", ",ww", ActionCategory.TEXT,
                R.string.act_title_title_case, R.string.act_desc_title_case,
                example = "hola mundo|", output = "Hola Mundo", selectedText = true),
            action("space_underscore", ",su", ActionCategory.TEXT,
                R.string.act_title_space_underscore, R.string.act_desc_space_underscore,
                example = "hola mundo|", output = "hola_mundo", selectedText = true),
            action("space_dash", ",sd", ActionCategory.TEXT,
                R.string.act_title_space_dash, R.string.act_desc_space_dash,
                example = "hola mundo|", output = "hola-mundo", selectedText = true),
            action("underscore_space", ",us", ActionCategory.TEXT,
                R.string.act_title_underscore_space, R.string.act_desc_underscore_space,
                example = "hola_mundo|", output = "hola mundo", selectedText = true),
            action("dash_space", ",ds", ActionCategory.TEXT,
                R.string.act_title_dash_space, R.string.act_desc_dash_space,
                example = "hola-mundo|", output = "hola mundo", selectedText = true),
            action("underscore_dash", ",u-", ActionCategory.TEXT,
                R.string.act_title_underscore_dash, R.string.act_desc_underscore_dash,
                example = "hola_mundo|", output = "hola-mundo", selectedText = true),
            action("dash_underscore", ",-u", ActionCategory.TEXT,
                R.string.act_title_dash_underscore, R.string.act_desc_dash_underscore,
                example = "hola-mundo|", output = "hola_mundo", selectedText = true),
            action("url_decode", ",ud", ActionCategory.TEXT,
                R.string.act_title_url_decode, R.string.act_desc_url_decode,
                example = "hola%20mundo|", output = "hola mundo", selectedText = true),
            action("url_encode", ",ue", ActionCategory.TEXT,
                R.string.act_title_url_encode, R.string.act_desc_url_encode,
                example = "hola mundo|", output = "hola%20mundo", selectedText = true),
            action("base64_encode", ",b64e", ActionCategory.TEXT,
                R.string.act_title_base64_encode, R.string.act_desc_base64_encode,
                example = "hola|", output = "aG9sYQ==", selectedText = true),
            action("base64_decode", ",b64d", ActionCategory.TEXT,
                R.string.act_title_base64_decode, R.string.act_desc_base64_decode,
                example = "aG9sYQ==|", output = "hola", selectedText = true),
            action("sort_lines", ",sl", ActionCategory.TEXT,
                R.string.act_title_sort_lines, R.string.act_desc_sort_lines,
                example = "c\na\nb|", output = "a\nb\nc", selectedText = true),
            action("unique_lines", ",ul", ActionCategory.TEXT,
                R.string.act_title_unique_lines, R.string.act_desc_unique_lines,
                example = "a\nb\na|", output = "a\nb", selectedText = true),
            action("reverse_lines", ",rl", ActionCategory.TEXT,
                R.string.act_title_reverse_lines, R.string.act_desc_reverse_lines,
                example = "1\n2\n3|", output = "3\n2\n1", selectedText = true),
            action("json_pretty", ",jp", ActionCategory.TEXT,
                R.string.act_title_json_pretty, R.string.act_desc_json_pretty,
                example = "[1,2]|", output = "[\n  1,\n  2\n]", selectedText = true),
            action("slugify", ",sgf", ActionCategory.TEXT,
                R.string.act_title_slugify, R.string.act_desc_slugify,
                example = "Hola Mundo!|", output = "hola-mundo", selectedText = true),
            action("word_count", ",wc", ActionCategory.TEXT,
                R.string.act_title_word_count, R.string.act_desc_word_count,
                example = "hola mundo|", output = "2 words, 10 chars", selectedText = true),
            action("uuid", ",uuid", ActionCategory.TEXT,
                R.string.act_title_uuid, R.string.act_desc_uuid,
                example = "|", output = "3f2a0c9e-8b1d-4c7a-9e2f-6a5b4c3d2e1f", selectedText = true),
            action("select_all", ",aa", ActionCategory.SELECTION,
                R.string.act_title_select_all, R.string.act_desc_select_all,
                example = "hola| mundo", output = "[hola mundo]"),
            action("select_before", ",sb", ActionCategory.SELECTION,
                R.string.act_title_select_before, R.string.act_desc_select_before,
                example = "hola| mundo", output = "[hola] mundo"),
            action("select_after", ",sa", ActionCategory.SELECTION,
                R.string.act_title_select_after, R.string.act_desc_select_after,
                example = "hola| mundo", output = "hola[ mundo]"),
            action("delete_all", ",dd", ActionCategory.DELETION,
                R.string.act_title_delete_all, R.string.act_desc_delete_all,
                example = "hola mundo|", output = ""),
            action("delete_before", ",db", ActionCategory.DELETION,
                R.string.act_title_delete_before, R.string.act_desc_delete_before,
                example = "hola| mundo", output = " mundo"),
            action("delete_after", ",da", ActionCategory.DELETION,
                R.string.act_title_delete_after, R.string.act_desc_delete_after,
                example = "hola| mundo", output = "hola"),
            action("trim_spaces", ",ts", ActionCategory.DELETION,
                R.string.act_title_trim_spaces, R.string.act_desc_trim_spaces,
                example = "  hola  |", output = "hola", selectedText = true),
            action("delete_blank_lines", ",ka", ActionCategory.DELETION,
                R.string.act_title_delete_blank_lines, R.string.act_desc_delete_blank_lines,
                example = "a\n\nb|", output = "a\nb", selectedText = true),
            action("cursor_start", ",cs", ActionCategory.CURSOR,
                R.string.act_title_cursor_start, R.string.act_desc_cursor_start,
                example = "hola mundo|", output = "|hola mundo"),
            action("cursor_end", ",ce", ActionCategory.CURSOR,
                R.string.act_title_cursor_end, R.string.act_desc_cursor_end,
                example = "hola| mundo", output = "hola mundo|"),
            action("copy_all", ",cc", ActionCategory.CLIPBOARD,
                R.string.act_title_copy_all, R.string.act_desc_copy_all,
                example = "hola mundo|", output = "hola mundo"),
            action("paste", ",pp", ActionCategory.CLIPBOARD,
                R.string.act_title_paste, R.string.act_desc_paste,
                example = "Hola |", output = "Hola mundo", clipboard = "mundo"),
            action("copy_before", ",cb", ActionCategory.CLIPBOARD,
                R.string.act_title_copy_before, R.string.act_desc_copy_before,
                example = "hola| mundo", output = "hola mundo"),
            action("copy_after", ",ca", ActionCategory.CLIPBOARD,
                R.string.act_title_copy_after, R.string.act_desc_copy_after,
                example = "hola| mundo", output = "hola mundo"),
            action("paste_numbers", ",pn", ActionCategory.CLIPBOARD,
                R.string.act_title_paste_numbers, R.string.act_desc_paste_numbers,
                example = "Tel: |", output = "Tel: 346001234", clipboard = "+34 600-12-34"),
            action("cut_all", ",xx", ActionCategory.CLIPBOARD,
                R.string.act_title_cut_all, R.string.act_desc_cut_all,
                example = "hola mundo|", output = ""),
            action("cut_before", ",xb", ActionCategory.CLIPBOARD,
                R.string.act_title_cut_before, R.string.act_desc_cut_before,
                example = "hola| mundo", output = " mundo"),
            action("cut_after", ",xa", ActionCategory.CLIPBOARD,
                R.string.act_title_cut_after, R.string.act_desc_cut_after,
                example = "hola| mundo", output = "hola"),
            action("share", ",sh", ActionCategory.ANDROID,
                R.string.act_title_share, R.string.act_desc_share,
                example = "hola|", output = "hola"),
            action("new_snippet", ",ns", ActionCategory.EXPANDA,
                R.string.act_title_new_snippet, R.string.act_desc_new_snippet,
                example = "hola|", output = "hola"),
            action("clipboard_history", ",ch", ActionCategory.EXPANDA,
                R.string.act_title_clipboard_history, R.string.act_desc_clipboard_history,
                example = "hola|", output = "hola"),
            action("toggle_suggestions", ",sg", ActionCategory.EXPANDA,
                R.string.act_title_toggle_suggestions, R.string.act_desc_toggle_suggestions,
                example = "hola|", output = "hola"),
        )

        /**
         * Built-in actions that are plain find-and-replace rules. The user can edit them like their
         * own replacements (but not delete them); edits are stored as the option [ruleKey].
         */
        val BUILT_IN_RULES: Map<String, CustomReplacement> = listOf(
            CustomReplacement(id = "space_underscore", find = " ", replace = "_"),
            CustomReplacement(id = "space_dash", find = " ", replace = "-"),
            CustomReplacement(id = "underscore_space", find = "_", replace = " "),
            CustomReplacement(id = "dash_space", find = "-", replace = " "),
            CustomReplacement(id = "underscore_dash", find = "_", replace = "-"),
            CustomReplacement(id = "dash_underscore", find = "-", replace = "_"),
            CustomReplacement(id = "trim_spaces", find = "^\\s+|\\s+$", replace = "", regex = true),
            CustomReplacement(id = "delete_blank_lines", find = "(?m)^[ \\t]*(?:\\r?\\n|$)", replace = "", regex = true),
        ).associateBy { it.id }

        fun ruleKey(actionId: String) = "rule.$actionId"

        private val MATH_IDS = setOf("math_replace", "math_append")

        /**
         * Built-in transforms with a JavaScript equivalent the user can read and edit
         * (assets/builtin-scripts/<id>.js). Replacement actions are edited as rules instead.
         */
        val SCRIPTABLE_IDS: List<String> get() = TRANSFORM_IDS.filter { it !in BUILT_IN_RULES }

        fun scriptKey(actionId: String) = "script.$actionId"

        /** The user's JavaScript version of built-in [actionId], or null while it runs natively. */
        fun builtInScript(actionId: String, options: Map<String, String>): String? =
            options[scriptKey(actionId)]?.takeIf { it.isNotBlank() && actionId in TRANSFORM_IDS && actionId !in BUILT_IN_RULES }

        fun isReplacementAction(actionId: String) = actionId in BUILT_IN_RULES

        /** The rule a built-in replacement action runs: the user's edit, or its default. */
        fun builtInRule(actionId: String, options: Map<String, String>): CustomReplacement? {
            val default = BUILT_IN_RULES[actionId] ?: return null
            val edited = options[ruleKey(actionId)]?.let { raw ->
                runCatching { CustomReplacement.fromJson(org.json.JSONObject(raw), requirePrefix = false) }.getOrNull()
            }
            return edited?.copy(id = actionId)?.takeIf { it.validationError() == null } ?: default
        }

        const val INDENT_TAB = "tab"
        val JSON_INDENT = ActionOption("json_pretty.indent", R.string.act_option_indent, listOf("2", "4", INDENT_TAB), "2")

        /** Settings the user can change for [actionId], shown in its detail sheet. */
        fun optionsFor(actionId: String): List<ActionOption> = when (actionId) {
            "json_pretty" -> listOf(JSON_INDENT)
            else -> emptyList()
        }

        /**
         * Built-in actions that only transform text, so they can be steps of a chain. Actions
         * that move the caret, copy, open something or insert new text are left out.
         */
        val TRANSFORM_IDS: List<String> = listOf(
            "uppercase", "lowercase", "sentence_case", "title_case", "remove_diacritics", "slugify",
            "space_underscore", "space_dash", "underscore_space", "dash_space", "underscore_dash", "dash_underscore",
            "trim_spaces", "delete_blank_lines", "sort_lines", "unique_lines", "reverse_lines",
            "url_decode", "url_encode", "base64_encode", "base64_decode", "json_pretty",
            "number_space", "number_period", "number_comma", "math_replace", "math_append", "word_count",
        )

        /**
         * The transform the user action or chain step [id] runs, or null when [id] is unknown.
         * Built-in transforms use the user's options (JSON indent, edited rules).
         */
        fun planFor(id: String, user: UserActions, options: Map<String, String>): TransformPlan? {
            user.chain(id)?.let { chain ->
                val steps = chain.steps.mapNotNull { stepFor(it, user, options) }
                return TransformPlan(steps, chain.scope).takeIf { steps.isNotEmpty() }
            }
            val step = stepFor(id, user, options) ?: return null
            // Calculations work on what is before the cursor, as the native version does.
            val scope = if (id in MATH_IDS && !user.contains(id)) ActionScope.BEFORE_CURSOR else user.scopeOf(id)
            return TransformPlan(listOf(step), scope)
        }

        /** One chain step; null for ids that no longer exist, which a chain then skips. */
        fun stepFor(id: String, user: UserActions, options: Map<String, String>): TransformStep? {
            user.replacement(id)?.let { rule -> return TransformStep.Native(rule::apply) }
            ActionChain.parseInlineRule(id)?.let { rule -> return TransformStep.Native(rule::apply) }
            user.script(id)?.let { script -> return TransformStep.Script(script.code) }
            if (id !in TRANSFORM_IDS) return null
            builtInScript(id, options)?.let { return TransformStep.Script(it) }
            val engine = ActionEngine()
            return TransformStep.Native { engine.processSelectedText(id, it, options) }
        }

        /** A custom replacement shown and run like any other text action. */
        fun customDefinition(rule: CustomReplacement): ActionDefinition = ActionDefinition(
            id = rule.id,
            shortcut = rule.shortcut,
            titleRes = R.string.act_custom_title,
            category = ActionCategory.CUSTOM,
            descriptionRes = R.string.act_custom_desc,
            example = ActionExample(input = "", output = ""),
            supportsSelectedText = true,
            label = rule.displayName,
        )

        fun scriptDefinition(script: UserScript): ActionDefinition = ActionDefinition(
            id = script.id,
            shortcut = script.shortcut,
            titleRes = R.string.act_script_title,
            category = ActionCategory.CUSTOM,
            descriptionRes = R.string.act_script_desc,
            example = ActionExample(input = "", output = ""),
            supportsSelectedText = true,
            label = script.displayName,
        )

        fun chainDefinition(chain: ActionChain): ActionDefinition = ActionDefinition(
            id = chain.id,
            shortcut = chain.shortcut,
            titleRes = R.string.act_chain_title,
            category = ActionCategory.CUSTOM,
            descriptionRes = R.string.act_chain_desc,
            example = ActionExample(input = "", output = ""),
            supportsSelectedText = true,
            label = chain.displayName,
        )

        /** The user's enabled, runnable actions: chains first, then replacements and scripts. */
        fun userDefinitions(user: UserActions): Sequence<ActionDefinition> =
            user.chains.asSequence().filter { it.enabled && it.isValid() }.map(::chainDefinition) +
                user.replacements.asSequence().filter { it.enabled && it.validationError() == null }.map(::customDefinition) +
                user.scripts.asSequence().filter { it.enabled && it.isValid() }.map(::scriptDefinition)

        /** Enabled built-in actions with the user's shortcuts, followed by the user's own actions. */
        fun activeDefinitions(
            enabledActionIds: Set<String>,
            shortcutOverrides: Map<String, String>,
            user: UserActions,
        ): Sequence<ActionDefinition> =
            definitions.asSequence()
                .filter { it.id in enabledActionIds }
                .map { definition ->
                    shortcutOverrides[definition.id]
                        ?.takeIf(String::isNotBlank)
                        ?.let { definition.copy(shortcut = it) }
                        ?: definition
                } + userDefinitions(user)

        private fun action(
            id: String,
            shortcut: String,
            category: ActionCategory,
            @StringRes title: Int,
            @StringRes description: Int,
            example: String,
            output: String,
            clipboard: String = "",
            selectedText: Boolean = false,
        ) = ActionDefinition(
            id = id,
            shortcut = shortcut,
            titleRes = title,
            category = category,
            descriptionRes = description,
            example = ActionExample(input = example, output = output, clipboard = clipboard),
            supportsSelectedText = selectedText,
        )

        /**
         * Builds the text and caret that the example's typed input produces, so the catalog
         * and the tests run exactly the same path as a real keyboard expansion.
         */
        fun exampleContext(definition: ActionDefinition): ActionContext {
            val before = definition.example.input.substringBefore('|')
            val after = definition.example.input.substringAfter('|')
            return ActionContext(
                text = before + definition.shortcut + after,
                cursor = before.length + definition.shortcut.length,
                clipboard = definition.example.clipboard,
            )
        }

        /**
         * Text as the user would read it after an outcome: selections are wrapped in brackets and
         * cursor-only actions show the caret as "|".
         */
        fun preview(outcome: ActionOutcome): String {
            val text = outcome.text
            val start = outcome.selectionStart
            val end = outcome.selectionEnd
            return when {
                start != end -> text.substring(0, start) + "[" + text.substring(start, end) + "]" + text.substring(end)
                outcome.definition.category == ActionCategory.CURSOR ->
                    text.substring(0, start) + "|" + text.substring(start)
                else -> text
            }
        }

        private val MATH_AT_END = Regex("""[-+]?\s*(?:\d+(?:\.\d+)?|\([^\n]+\))(?:\s*[-+*/%^]\s*(?:\d+(?:\.\d+)?|\([^\n]+\)))+\s*$""")
        private val NUMBER = Regex("""(?<![\p{L}\d])[-+]?\d[\d.,]*(?![\p{L}\d])""")
        private val US_THOUSANDS_COMMA = Regex("""^-?\d{1,3},\d{3}$""")

        private fun formatResult(value: BigDecimal): String =
            value.stripTrailingZeros().toPlainString()

        private fun removeDiacritics(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")

        private fun sentenceCase(value: String): String {
            var capitalize = true
            return buildString(value.length) {
                value.forEach { char ->
                    if (char.isLetter()) {
                        append(if (capitalize) char.titlecaseChar() else char.lowercaseChar())
                        capitalize = false
                    } else {
                        append(char)
                        if (char in ".!?\n") capitalize = true
                    }
                }
            }
        }

        private fun titleCase(value: String): String = buildString(value.length) {
            var boundary = true
            value.forEachIndexed { index, char ->
                if (char.isLetter()) {
                    append(if (boundary) char.titlecaseChar() else char.lowercaseChar())
                    boundary = false
                } else {
                    append(char)
                    val isApostrophe = (char == '\'' || char == '’') &&
                        index > 0 && value[index - 1].isLetter() &&
                        value.getOrNull(index + 1)?.isLetter() == true
                    boundary = !char.isDigit() && !isApostrophe
                }
            }
        }

        private fun decodeUrl(value: String): String? = runCatching {
            URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
        }.getOrNull()

        private fun encodeUrl(value: String): String =
            URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

        private fun decodeBase64(value: String): String? = runCatching {
            String(Base64.getDecoder().decode(value.trim()), Charsets.UTF_8)
        }.getOrNull()

        private fun formatJson(value: String, indent: String): String? {
            val trimmed = value.trim()
            val spaces = if (indent == INDENT_TAB) 1 else indent.toIntOrNull() ?: 2
            val formatted = runCatching {
                when {
                    trimmed.startsWith("{") -> JSONObject(trimmed).toString(spaces)
                    trimmed.startsWith("[") -> JSONArray(trimmed).toString(spaces)
                    else -> null
                }
            }.getOrNull() ?: return null
            if (indent != INDENT_TAB) return formatted
            // org.json only indents with spaces: with a width of 1, each leading space is one level.
            return formatted.lines().joinToString("\n") { line ->
                val depth = line.length - line.trimStart(' ').length
                "\t".repeat(depth) + line.substring(depth)
            }
        }

        private fun slugify(value: String): String = removeDiacritics(value)
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')

        private fun countWordsAndChars(value: String): String {
            val words = value.trim().takeIf(String::isNotEmpty)?.split(Regex("\\s+"))?.size ?: 0
            return "$words words, ${value.length} chars"
        }
    }
}
