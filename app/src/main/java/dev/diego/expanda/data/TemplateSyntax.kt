package dev.diego.expanda.data

/**
 * Espanso template syntax shared by the renderer and visual editor.
 *
 * Espanso only treats `{{name}}` and `{{name.subname}}` as variable references.
 * A single `{...}` is ordinary replacement text and must never be interpreted as
 * a template command. Rust regex's `\w` is Unicode-aware, so the word definition
 * below mirrors it closely on Android/JVM (letters, marks, numbers, connector
 * punctuation, and join controls).
 */
internal const val ESPANSO_WORD_PATTERN = "[\\p{L}\\p{M}\\p{N}\\p{Pc}\\u200C\\u200D]+"

/** Group 1 = full reference expression, group 2 = variable name, group 3 = subname. */
internal const val TEMPLATE_VARIABLE_REFERENCE_PATTERN =
    "\\{\\{\\s*(($ESPANSO_WORD_PATTERN)(?:\\.($ESPANSO_WORD_PATTERN))?)(?:\\s*\\|\\s*([A-Za-z0-9_:|,\\s-]+?))?\\s*\\}\\}"

internal val TEMPLATE_VARIABLE_REFERENCE = Regex(TEMPLATE_VARIABLE_REFERENCE_PATTERN)
private val ESPANSO_WORD = Regex("^$ESPANSO_WORD_PATTERN$")

internal fun referencedVariableNames(template: String): Set<String> =
    TEMPLATE_VARIABLE_REFERENCE.findAll(template)
        .map { it.groupValues[2] }
        .toSet()

internal fun isEspansoWord(value: String): Boolean =
    value.isNotEmpty() && ESPANSO_WORD.matches(value)

/** Espanso form layout placeholders such as `[[name]]` or `[[name=default]]`. */
internal val FORM_FIELD_PLACEHOLDER = Regex("""\[\[([^]{}]+)]]""")

/** Stricter placeholder matcher with separate name and inline-default capture groups. */
internal val FORM_FIELD_INLINE = Regex(
    """\[\[\s*($ESPANSO_WORD_PATTERN)\s*(?:=([^]]*))?\s*]]""",
)

internal data class FormFieldPlaceholder(
    val name: String,
    val inlineDefault: String = "",
)

internal fun parseFormFieldPlaceholders(layout: String): List<FormFieldPlaceholder> =
    FORM_FIELD_INLINE.findAll(layout).map { match ->
        FormFieldPlaceholder(
            name = match.groupValues[1],
            inlineDefault = match.groupValues[2].trim(),
        )
    }.toList()

internal fun formFieldNames(layout: String): List<String> =
    parseFormFieldPlaceholders(layout).map(FormFieldPlaceholder::name).distinct()

internal fun formFieldInlineDefaults(layout: String): Map<String, String> =
    parseFormFieldPlaceholders(layout)
        .mapNotNull { placeholder ->
            placeholder.inlineDefault.takeIf(String::isNotBlank)?.let { placeholder.name to it }
        }
        .toMap()

internal fun setFormFieldInlineDefault(
    layout: String,
    fieldName: String,
    default: String,
): String {
    val token = if (default.isBlank()) "[[$fieldName]]" else "[[$fieldName=$default]]"
    val pattern = Regex(
        """\[\[\s*${Regex.escape(fieldName)}\s*(?:=[^]]*)?\s*]]""",
    )
    return if (pattern.containsMatchIn(layout)) {
        pattern.replace(layout, token)
    } else {
        layout
    }
}

internal fun removeFormFieldPlaceholder(layout: String, fieldName: String): String =
    Regex("""\[\[\s*${Regex.escape(fieldName)}\s*(?:=[^]]*)?\s*]]""")
        .replace(layout, "")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
