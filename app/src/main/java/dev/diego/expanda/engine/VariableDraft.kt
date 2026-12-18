package dev.diego.expanda.engine

import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.formFieldInlineDefaults
import dev.diego.expanda.data.formFieldNames
import dev.diego.expanda.data.setFormFieldInlineDefault
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId
import java.util.Locale

/**
 * Variable types the editor can create and edit.
 *
 * Any `type` string outside this list (for example a future or foreign Espanso type)
 * has no editable model: [fromType] returns null and the caller must keep the
 * original [TemplateVariable] untouched.
 */
enum class EditableVariableType(val type: String) {
    TEXT("echo"),
    DATE("date"),
    CLIPBOARD("clipboard"),
    RANDOM("random"),
    CHOICE("choice"),
    FORM("form"),
    MATCH("match"),
    COUNTER("counter"),
    UUID("uuid"),
    CONTACT("contact"),
    PLUGIN("plugin"),
    ;

    /** Name suggested for a new variable of this type. */
    val defaultName: String get() = name.lowercase(Locale.ROOT)

    companion object {
        fun fromType(type: String?): EditableVariableType? =
            entries.firstOrNull { it.type.equals(type?.trim(), ignoreCase = true) }
    }
}

enum class FormFieldKind(val type: String, val multiline: Boolean = false) {
    TEXT("text"),
    MULTILINE("text", multiline = true),
    CHOICE("choice"),
    DATE("date"),
    TIME("time"),
}

data class FormFieldConfig(
    val kind: FormFieldKind = FormFieldKind.TEXT,
    val defaultValue: String = "",
    val options: List<String> = emptyList(),
)

/** One entry of a choice list. [value] is the id inserted when it differs from the label. */
data class ChoiceOption(
    val label: String,
    val value: String? = null,
)

enum class UuidFormat(val param: String) {
    FULL(""),
    SHORT("short"),
    COMPACT("compact"),
    UPPER("upper"),
    ;

    companion object {
        fun fromParam(raw: String?): UuidFormat =
            entries.firstOrNull { it.param.equals(raw?.trim(), ignoreCase = true) } ?: FULL
    }
}

/**
 * Editable state of one variable. Every field has a neutral default so a draft can be
 * created for a new variable, or filled from an existing one with [fromVariable].
 *
 * [toVariable] rewrites only the params the editor owns. Unknown keys (extensions such as
 * `x_expanda:*`, or keys written by other tools) are copied through unchanged.
 */
data class VariableDraft(
    val type: EditableVariableType,
    val text: String = "",
    val dateFormat: String = "%Y-%m-%d",
    val dateSpec: DateSpec = DateSpec(),
    val dateLocale: String = "",
    val dateTimezone: String = "",
    val randomFromList: Boolean = false,
    val randomLength: Int = DEFAULT_RANDOM_LENGTH,
    val randomAlphabet: String = ALPHANUMERIC,
    val randomChoices: List<String> = emptyList(),
    val choiceOptions: List<ChoiceOption> = emptyList(),
    val formLayout: String = "",
    val formFields: Map<String, FormFieldConfig> = emptyMap(),
    val matchTrigger: String = "",
    /** Empty means "use the variable name", the same default the renderer applies. */
    val counterKey: String = "",
    val counterStart: Long = 1L,
    val counterStep: Long = 1L,
    val counterPad: Int = 0,
    val counterPrefix: String = "",
    val uuidFormat: UuidFormat = UuidFormat.FULL,
    val contactField: String = "",
    val contactFallback: String = "",
    val pluginId: String = "",
    val pluginKey: String = "",
    val pluginFallback: String = "",
) {
    /** True when the draft can be saved without producing an empty or broken variable. */
    fun isValid(): Boolean = when (type) {
        EditableVariableType.TEXT,
        EditableVariableType.CLIPBOARD,
        EditableVariableType.UUID,
        EditableVariableType.CONTACT,
        -> true

        EditableVariableType.DATE ->
            dateTimezone.isBlank() || runCatching { ZoneId.of(dateTimezone.trim()) }.isSuccess

        EditableVariableType.RANDOM ->
            !randomFromList || randomChoices.any(String::isNotBlank)

        EditableVariableType.CHOICE ->
            choiceOptions.isNotEmpty() && choiceOptions.all {
                it.label.isNotBlank() && (it.value == null || it.value.isNotBlank())
            }

        EditableVariableType.FORM -> formLayout.isNotBlank()
        EditableVariableType.MATCH -> matchTrigger.isNotBlank()
        EditableVariableType.COUNTER -> counterStep != 0L
        EditableVariableType.PLUGIN -> pluginId.isNotBlank()
    }

    /** Builds the variable to store. [name] is already validated by the caller. */
    fun toVariable(
        name: String,
        original: TemplateVariable?,
        injectVars: Boolean,
    ): TemplateVariable {
        val base = original
            ?.takeIf { EditableVariableType.fromType(it.type) == type }
            ?.let { VariableParams.parse(it.paramsJson) }
            ?: JSONObject()
        return TemplateVariable(
            name = name,
            type = type.type,
            paramsJson = toParams(base, name).toString(),
            dependsOn = original?.dependsOn.orEmpty(),
            injectVars = injectVars,
        )
    }

    internal fun toParams(base: JSONObject, name: String): JSONObject = when (type) {
        EditableVariableType.TEXT -> base.replacing(setOf("echo", "value"), "echo" to text)

        EditableVariableType.DATE -> base.replacing(
            setOf("format", "offset", "locale", "timezone", "tz", DateSpec.PARAM_WEEKDAY, DateSpec.PARAM_MONTH_EDGE),
            "format" to dateFormat.ifBlank { "%Y-%m-%d" },
            "offset" to dateSpec.offsetSeconds,
            "locale" to dateLocale.trim().takeIf(String::isNotEmpty),
            "timezone" to dateTimezone.trim().takeIf(String::isNotEmpty),
            DateSpec.PARAM_WEEKDAY to dateSpec.nextWeekday?.let { DateSpec.weekdayParam(it) },
            DateSpec.PARAM_MONTH_EDGE to dateSpec.monthEdge?.param,
        )

        // Clipboard has no configuration; whatever is stored is kept as is.
        EditableVariableType.CLIPBOARD -> base

        EditableVariableType.RANDOM ->
            if (randomFromList) {
                base.replacing(
                    setOf("choices", "length", "alphabet"),
                    "choices" to JSONArray(randomChoices.map(String::trim).filter(String::isNotEmpty)),
                )
            } else {
                base.replacing(
                    setOf("choices", "length", "alphabet"),
                    "length" to randomLength.coerceIn(1, MAX_RANDOM_LENGTH),
                    "alphabet" to randomAlphabet.ifBlank { ALPHANUMERIC },
                )
            }

        EditableVariableType.CHOICE -> base.replacing(
            setOf("values"),
            "values" to choiceValuesJson(choiceOptions),
        )

        EditableVariableType.FORM -> {
            val layout = formLayoutWithDefaults()
            val inline = formFieldInlineDefaults(layout)
            base.replacing(
                setOf("layout", "fields"),
                "layout" to layout,
                "fields" to formFieldsJson(layout, inline).takeIf { it.length() > 0 },
            )
        }

        EditableVariableType.MATCH -> base.replacing(
            setOf("trigger", "match", "name"),
            "trigger" to matchTrigger.trim(),
        )

        EditableVariableType.COUNTER -> base.replacing(
            setOf("key", "name", "start", "step", "pad", "prefix"),
            "key" to counterKey.trim().ifBlank { name },
            "start" to counterStart,
            "step" to counterStep,
            "pad" to counterPad.coerceIn(0, MAX_COUNTER_PAD).takeIf { it > 0 },
            "prefix" to counterPrefix.takeIf(String::isNotEmpty),
        )

        EditableVariableType.UUID -> base.replacing(
            setOf("format"),
            "format" to uuidFormat.param.takeIf(String::isNotEmpty),
        )

        EditableVariableType.CONTACT -> base.replacing(
            setOf("field", "key", "name", "default", "fallback"),
            "field" to contactField.trim().ifBlank { name },
            "default" to contactFallback.takeIf(String::isNotEmpty),
        )

        EditableVariableType.PLUGIN -> base.replacing(
            setOf("plugin", "provider", "key", "var", "action", "fallback", "default"),
            "plugin" to pluginId.trim().takeIf(String::isNotEmpty),
            "key" to pluginKey.trim().ifBlank { name },
            "fallback" to pluginFallback.takeIf(String::isNotEmpty),
        )
    }

    private fun formLayoutWithDefaults(): String {
        var layout = formLayout
        formFieldNames(layout).forEach { field ->
            val config = formFields[field] ?: FormFieldConfig()
            layout = setFormFieldInlineDefault(layout, field, config.defaultValue)
        }
        return layout
    }

    private fun formFieldsJson(layout: String, inline: Map<String, String>): JSONObject {
        val fields = JSONObject()
        formFieldNames(layout).forEach { field ->
            val config = formFields[field] ?: FormFieldConfig()
            fields.put(
                field,
                JSONObject().apply {
                    if (config.kind.type != "text") put("type", config.kind.type)
                    if (config.kind.multiline) put("multiline", true)
                    if (config.defaultValue.isNotBlank() && inline[field] != config.defaultValue) {
                        put("default", config.defaultValue)
                    }
                    if (config.kind == FormFieldKind.CHOICE) put("values", JSONArray(config.options))
                },
            )
        }
        return fields
    }

    companion object {
        const val DEFAULT_RANDOM_LENGTH = 12
        const val MAX_RANDOM_LENGTH = 256
        const val MAX_COUNTER_PAD = 16
        const val ALPHANUMERIC = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

        /** Returns null for types this editor does not model. Those must be preserved verbatim. */
        fun fromVariable(variable: TemplateVariable): VariableDraft? {
            val type = EditableVariableType.fromType(variable.type) ?: return null
            val p = VariableParams.parse(variable.paramsJson)
            return when (type) {
                EditableVariableType.TEXT -> VariableDraft(type, text = VariableParams.firstNonBlank(p, "echo", "value"))

                EditableVariableType.DATE -> VariableDraft(
                    type = type,
                    dateFormat = VariableParams.firstNonBlank(p, "format").ifBlank { "%Y-%m-%d" },
                    dateSpec = DateSpec.fromParams(p),
                    dateLocale = p.optString("locale"),
                    dateTimezone = VariableParams.firstNonBlank(p, "timezone", "tz"),
                )

                EditableVariableType.CLIPBOARD -> VariableDraft(type)

                EditableVariableType.RANDOM -> VariableDraft(
                    type = type,
                    randomFromList = p.has("choices"),
                    randomChoices = VariableParams.splitLines(ChoiceLists.toEditorText(p.opt("choices"))),
                    randomLength = p.optInt("length", DEFAULT_RANDOM_LENGTH),
                    randomAlphabet = if (p.has("alphabet")) p.optString("alphabet") else ALPHANUMERIC,
                )

                EditableVariableType.CHOICE -> VariableDraft(
                    type = type,
                    choiceOptions = choiceOptionsFrom(p.optJSONArray("values")),
                )

                EditableVariableType.FORM -> {
                    val layout = p.optString("layout")
                    VariableDraft(
                        type = type,
                        formLayout = layout,
                        formFields = mergedFormFields(layout, p.optJSONObject("fields")),
                    )
                }

                EditableVariableType.MATCH -> VariableDraft(
                    type = type,
                    matchTrigger = VariableParams.firstNonBlank(p, "trigger", "match", "name"),
                )

                EditableVariableType.COUNTER -> VariableDraft(
                    type = type,
                    counterKey = VariableParams.firstNonBlank(p, "key", "name"),
                    counterStart = VariableParams.longParam(p, "start", 1L),
                    counterStep = VariableParams.longParam(p, "step", 1L).takeIf { it != 0L } ?: 1L,
                    counterPad = p.optInt("pad", 0).coerceIn(0, MAX_COUNTER_PAD),
                    counterPrefix = p.optString("prefix"),
                )

                EditableVariableType.UUID -> VariableDraft(
                    type = type,
                    uuidFormat = UuidFormat.fromParam(p.optString("format")),
                )

                EditableVariableType.CONTACT -> VariableDraft(
                    type = type,
                    contactField = VariableParams.firstNonBlank(p, "field", "key", "name"),
                    contactFallback = VariableParams.firstNonBlank(p, "default", "fallback"),
                )

                EditableVariableType.PLUGIN -> VariableDraft(
                    type = type,
                    pluginId = VariableParams.firstNonBlank(p, "plugin", "provider"),
                    pluginKey = VariableParams.firstNonBlank(p, "key", "var", "action"),
                    pluginFallback = VariableParams.firstNonBlank(p, "fallback", "default"),
                )
            }
        }

        private fun choiceOptionsFrom(array: JSONArray?): List<ChoiceOption> {
            if (array == null) return emptyList()
            return buildList {
                for (index in 0 until array.length()) {
                    when (val item = array.opt(index)) {
                        is JSONObject -> {
                            val label = item.optString("label", item.optString("id"))
                            if (label.isBlank()) continue
                            add(ChoiceOption(label, item.optString("id", item.optString("value", label))))
                        }

                        else -> item?.toString()?.takeIf(String::isNotBlank)?.let { add(ChoiceOption(it)) }
                    }
                }
            }
        }

        private fun choiceValuesJson(options: List<ChoiceOption>): JSONArray = JSONArray().apply {
            options.filter { it.label.isNotBlank() }.forEach { option ->
                val value = option.value
                if (value != null) {
                    put(JSONObject().put("label", option.label.trim()).put("id", value.trim()))
                } else {
                    put(option.label.trim())
                }
            }
        }

        private fun mergedFormFields(layout: String, fields: JSONObject?): Map<String, FormFieldConfig> {
            val fromJson = parseFormFields(fields)
            val inline = formFieldInlineDefaults(layout)
            return (formFieldNames(layout) + fromJson.keys).distinct().associateWith { name ->
                val base = fromJson[name] ?: FormFieldConfig()
                inline[name]?.let { base.copy(defaultValue = it) } ?: base
            }
        }

        private fun parseFormFields(fields: JSONObject?): Map<String, FormFieldConfig> {
            if (fields == null) return emptyMap()
            return buildMap {
                fields.keys().forEach { name ->
                    val definition = fields.optJSONObject(name) ?: return@forEach
                    val kind = when {
                        definition.optBoolean("multiline") -> FormFieldKind.MULTILINE
                        definition.optString("type").equals("list", ignoreCase = true) -> FormFieldKind.CHOICE
                        else -> FormFieldKind.entries.firstOrNull {
                            !it.multiline && it.type.equals(definition.optString("type"), ignoreCase = true)
                        } ?: FormFieldKind.TEXT
                    }
                    put(
                        name,
                        FormFieldConfig(
                            kind = kind,
                            defaultValue = definition.optString("default"),
                            options = VariableParams.stringList(definition.opt("values")),
                        ),
                    )
                }
            }
        }
    }
}

/** Serialization helpers shared by [VariableDraft] and the editor. */
object VariableParams {
    fun parse(json: String?): JSONObject =
        runCatching { JSONObject(json.orEmpty()) }.getOrElse { JSONObject() }

    /** First non-blank string among [keys], mirroring how the renderer reads aliases. */
    fun firstNonBlank(params: JSONObject, vararg keys: String): String =
        keys.asSequence().map { params.optString(it) }.firstOrNull(String::isNotBlank).orEmpty()

    fun longParam(params: JSONObject, key: String, default: Long): Long =
        params.optString(key).toLongOrNull() ?: params.optLong(key, default)

    fun splitLines(text: String): List<String> =
        text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()

    fun stringList(value: Any?): List<String> = when (value) {
        is JSONArray -> (0 until value.length()).mapNotNull { index ->
            value.optString(index).takeIf(String::isNotBlank)
        }
        is String -> splitLines(value)
        else -> emptyList()
    }

}

/**
 * Copies this object, removes every key in [owned], then writes the non-null [values].
 * Keys outside [owned] are never touched.
 */
internal fun JSONObject.replacing(owned: Set<String>, vararg values: Pair<String, Any?>): JSONObject {
    val copy = JSONObject(toString())
    owned.forEach { copy.remove(it) }
    values.forEach { (key, value) -> if (value != null) copy.put(key, value) }
    return copy
}

/** Renders a counter's first [count] values the way the renderer formats them. */
fun counterPreview(start: Long, step: Long, pad: Int, prefix: String, count: Int = 3): List<String> =
    (0 until count).map { index ->
        val value = (start + step * index).toString()
        prefix + if (pad > 0) value.padStart(pad.coerceIn(0, VariableDraft.MAX_COUNTER_PAD), '0') else value
    }

/** Turns free text into a valid form field name: lowercase, `[a-z0-9_]`, no leading digit. */
fun normalizeFormFieldName(value: String): String {
    val normalized = value.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]+"), "_").trim('_')
    return when {
        normalized.isBlank() -> ""
        normalized.first().isDigit() -> "field_$normalized"
        else -> normalized
    }
}
