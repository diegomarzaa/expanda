package dev.diego.expanda.engine

import dev.diego.expanda.data.FORM_FIELD_PLACEHOLDER
import dev.diego.expanda.data.TEMPLATE_VARIABLE_REFERENCE_PATTERN
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

/** A field that must be completed before a rendered replacement is inserted. */
data class TemplateFieldRequest(
    val name: String,
    val label: String = name,
    val token: String,
    val defaultValue: String = "",
    /** Range in [RenderedTemplate.text] occupied by the default value. */
    val start: Int = 0,
    val end: Int = start,
    val occurrence: Int = 0,
    val inputType: TemplateFieldInputType = TemplateFieldInputType.TEXT,
    val options: List<String> = emptyList(),
    /** Values inserted for [options], preserving Espanso choice label/id pairs. */
    val optionValues: List<String> = options,
    val multiline: Boolean = false,
)

typealias TemplateField = TemplateFieldRequest

enum class TemplateFieldInputType { TEXT, CHOICE, DATE, TIME }

enum class TemplateActionType { SEND }

/** A non-text operation requested by a template. */
data class TemplateActionRequest(
    val type: TemplateActionType,
    val token: String,
    /** Position in the rendered text at which the action was declared. */
    val position: Int,
)

data class RenderedTemplate(
    val text: String,
    val cursorOffset: Int,
    val fields: List<TemplateFieldRequest> = emptyList(),
    val actions: List<TemplateActionRequest> = emptyList(),
    val unresolvedTokens: List<String> = emptyList(),
    internal val hasExplicitCursor: Boolean = false,
) {
    val formFields: List<TemplateFieldRequest> get() = fields
    val requiresInput: Boolean get() = fields.isNotEmpty()

    /**
     * Applies form values from right to left, so nested and repeated fields keep
     * valid source ranges while earlier replacements are made.
     */
    fun fillFields(values: Map<String, String>): RenderedTemplate {
        if (fields.isEmpty()) return this
        var result = text
        var cursor = cursorOffset
        fields.sortedWith(compareByDescending<TemplateFieldRequest> { it.start }.thenByDescending { it.end })
            .forEach { field ->
                val value = values[field.name]
                    ?: values[field.label]
                    ?: field.defaultValue
                val start = field.start.coerceIn(0, result.length)
                val end = field.end.coerceIn(start, result.length)
                result = result.replaceRange(start, end, value)
                val delta = value.length - (end - start)
                cursor = when {
                    cursor >= end -> cursor + delta
                    cursor > start -> start + value.length
                    else -> cursor
                }
            }
        return copy(
            text = result,
            cursorOffset = cursor.coerceIn(0, result.length),
            fields = emptyList(),
        )
    }
}

private fun String.unescapeVariableInjections(): String =
    replace("\\{\\{", "{{").replace("\\}\\}", "}}")

private fun RenderedTemplate.unescapeVariableInjections(): RenderedTemplate {
    if ("\\{\\{" !in text && "\\}\\}" !in text) return this

    fun mappedOffset(offset: Int): Int = text
        .substring(0, offset.coerceIn(0, text.length))
        .replace("\\{\\{", "{{")
        .replace("\\}\\}", "}}")
        .length

    val unescaped = text.unescapeVariableInjections()
    return copy(
        text = unescaped,
        cursorOffset = mappedOffset(cursorOffset).coerceIn(0, unescaped.length),
        fields = fields.map { field ->
            field.copy(
                start = mappedOffset(field.start),
                end = mappedOffset(field.end),
            )
        },
        actions = actions.map { action -> action.copy(position = mappedOffset(action.position)) },
    )
}

/**
 * Renders the portable part of Espanso's template language.
 *
 * Variable references follow Espanso syntax: `{{name}}`, `{{name.subname}}`,
 * or piped transforms `{{name | upper | trim}}`. Single braces are literal text.
 * Supported portable variable types: echo, date, random, clipboard, match,
 * choice, form, counter, uuid, contact, and plugin.
 */
class TemplateRenderer(
    private val clock: Clock = Clock.systemDefaultZone(),
    private val clipboard: () -> String = { "" },
    private val matchResolver: (String) -> TextMatch? = { null },
    private val random: Random = Random.Default,
    private val counterProvider: ((key: String, start: Long, step: Long) -> Long)? = null,
    private val contactResolver: (key: String) -> String? = { null },
    private val pluginVariableResolver: (pluginId: String, key: String, paramsJson: String) -> String? = { _, _, _ -> null },
) {
    private val fallbackCounters = mutableMapOf<String, Long>()

    fun render(template: String, fieldValues: Map<String, String> = emptyMap()): RenderedTemplate =
        render(template, variables = emptyList(), expansionMatch = null, fieldValues = fieldValues)

    fun render(
        template: String,
        variables: List<TemplateVariable>,
        expansionMatch: ExpansionMatch? = null,
        fieldValues: Map<String, String> = emptyMap(),
    ): RenderedTemplate = renderWithScope(
        template = template,
        localVariables = variables,
        globalVariables = emptyList(),
        expansionMatch = expansionMatch,
        fieldValues = fieldValues,
    )

    /** Convenience overload for a regex expansion's captures. */
    fun render(
        template: String,
        expansionMatch: ExpansionMatch,
        variables: List<TemplateVariable> = emptyList(),
        fieldValues: Map<String, String> = emptyMap(),
    ): RenderedTemplate = render(template, variables, expansionMatch, fieldValues)

    /** Selects a replacement and renders the variables owned by the canonical match. */
    fun render(
        match: TextMatch,
        expansionMatch: ExpansionMatch? = null,
        fieldValues: Map<String, String> = emptyMap(),
        manualIndex: Int? = null,
        globalVariables: List<TemplateVariable> = emptyList(),
    ): RenderedTemplate {
        val selected = TemplateSelector(random).select(match, manualIndex)
        return renderWithScope(
            template = selected.text,
            localVariables = match.vars,
            globalVariables = globalVariables,
            expansionMatch = expansionMatch,
            fieldValues = fieldValues,
        )
    }

    private fun renderWithScope(
        template: String,
        localVariables: List<TemplateVariable>,
        globalVariables: List<TemplateVariable>,
        expansionMatch: ExpansionMatch?,
        fieldValues: Map<String, String>,
    ): RenderedTemplate {
        val variables = (localVariables + globalVariables).distinctBy(TemplateVariable::name)
        val context = RenderContext(
            variables = variables,
            globalVariables = globalVariables,
            expansionMatch = expansionMatch,
            now = Instant.now(clock).atZone(clock.zone),
        )
        val rendered = renderInternal(template, context, depth = 0)
            .unescapeVariableInjections()
        return if (fieldValues.isEmpty()) rendered else rendered.fillFields(fieldValues)
    }

    private fun renderInternal(
        template: String,
        context: RenderContext,
        depth: Int,
    ): RenderedTemplate {
        if (depth > MAX_REFERENCE_DEPTH) {
            return RenderedTemplate(
                text = template.take(MAX_RENDERED_CHARS),
                cursorOffset = template.length.coerceAtMost(MAX_RENDERED_CHARS),
                unresolvedTokens = VARIABLE_REFERENCE.findAll(template).map { it.value }.toList(),
            )
        }

        var cursorOffset: Int? = null
        val result = StringBuilder()
        val fields = mutableListOf<TemplateFieldRequest>()
        val actions = mutableListOf<TemplateActionRequest>()
        val unresolved = mutableListOf<String>()
        var sourceIndex = 0

        for (tokenMatch in TEMPLATE_TOKEN.findAll(template)) {
            if (result.length >= MAX_RENDERED_CHARS) break
            appendCapped(result, template, sourceIndex, tokenMatch.range.first)
            val baseOffset = result.length

            if (tokenMatch.value == CURSOR_MARKER) {
                cursorOffset = baseOffset
            } else {
                val expression = tokenMatch.groups[1]?.value.orEmpty()
                val pipeChain = tokenMatch.groups[4]?.value
                val rawOutput = resolveReference(expression, tokenMatch.value, context, depth)
                val output = if (rawOutput != null && !pipeChain.isNullOrBlank() && rawOutput.fields.isEmpty()) {
                    val transformed = applyPipes(rawOutput.text, pipeChain)
                    rawOutput.copy(
                        text = transformed,
                        cursorOffset = rawOutput.cursorOffset?.coerceIn(0, transformed.length),
                    )
                } else {
                    rawOutput
                }
                if (output == null) {
                    appendCapped(result, tokenMatch.value, 0, tokenMatch.value.length)
                    unresolved += tokenMatch.value
                } else {
                    val appendedStart = result.length
                    appendCapped(result, output.text, 0, output.text.length)
                    val appendedLength = result.length - appendedStart
                    if (output.hasExplicitCursor && output.cursorOffset != null) {
                        cursorOffset = baseOffset + output.cursorOffset.coerceIn(0, appendedLength)
                    }
                    fields += output.fields.mapNotNull { field ->
                        val start = baseOffset + field.start
                        val end = baseOffset + field.end
                        if (start > result.length) null else {
                            val occurrence = fields.count { existing -> existing.name == field.name }
                            field.copy(
                                start = start,
                                end = end.coerceIn(start, result.length),
                                occurrence = occurrence,
                            )
                        }
                    }
                    actions += output.actions.map { action ->
                        action.copy(position = (baseOffset + action.position).coerceAtMost(result.length))
                    }
                    unresolved += output.unresolvedTokens
                }
            }
            sourceIndex = tokenMatch.range.last + 1
        }
        if (result.length < MAX_RENDERED_CHARS && sourceIndex < template.length) {
            appendCapped(result, template, sourceIndex, template.length)
        }
        return RenderedTemplate(
            text = result.toString(),
            cursorOffset = (cursorOffset ?: result.length).coerceIn(0, result.length),
            fields = fields,
            actions = actions,
            unresolvedTokens = unresolved,
            hasExplicitCursor = cursorOffset != null,
        )
    }

    private fun appendCapped(sb: StringBuilder, text: CharSequence, start: Int, end: Int) {
        val remaining = MAX_RENDERED_CHARS - sb.length
        if (remaining <= 0 || end <= start) return
        val sliceEnd = minOf(end, start + remaining)
        sb.append(text, start, sliceEnd)
    }

    private fun resolveReference(
        expression: String,
        originalToken: String,
        context: RenderContext,
        depth: Int,
    ): TokenOutput? {
        val separator = expression.indexOf('.')
        if (separator > 0) {
            val variableName = expression.substring(0, separator)
            val subname = expression.substring(separator + 1)
            val variable = context.variables.firstOrNull { it.name == variableName }
            if (variable != null && variable.type.equals("form", ignoreCase = true)) {
                return formFieldOutput(variable, subname, originalToken, context, depth)
            }
            return null
        }

        context.variables.firstOrNull { it.name == expression }?.let { variable ->
            if (variable.type.equals("form", ignoreCase = true)) {
                return formLayoutOutput(variable, originalToken, context, depth)
            }
            return resolveVariable(variable, context, depth)
        }

        context.expansionMatch?.let { expansion ->
            expansion.namedCaptureGroups[expression]?.let { return TokenOutput(it.orEmpty()) }
            expression.toIntOrNull()?.let { index ->
                expansion.capture(index)?.let { return TokenOutput(it.orEmpty()) }
            }
        }
        return null
    }

    private fun resolveVariable(
        variable: TemplateVariable,
        context: RenderContext,
        depth: Int,
    ): TokenOutput? {
        context.cachedVariables[variable.name]?.let { return it }
        if (depth > MAX_REFERENCE_DEPTH || !context.resolvingVariables.add(variable.name)) return null

        return try {
            for (dependency in variable.dependsOn) {
                val dependencyVariable = context.variables.firstOrNull { it.name == dependency } ?: return null
                if (resolveVariable(dependencyVariable, context, depth + 1) == null) return null
            }

            val rawParams = parseParams(variable.paramsJson)
            val params = if (variable.injectVars) {
                try {
                    expandParams(rawParams, context, depth + 1)
                } catch (_: UnresolvedVariableReference) {
                    return null
                }
            } else {
                rawParams
            }
            val type = variable.type.lowercase(Locale.ROOT)
            val output = when (type) {
                "echo" -> TokenOutput(params.string("echo", "value"))
                "date" -> dateOutput(
                    pattern = params.string("format").ifBlank { "yyyy-MM-dd" },
                    context = context,
                    offsetSeconds = DateFormatMapper.parseOffsetSeconds(params.string("offset")),
                    locale = params.locale(),
                    timezone = params.timezone(context.now.zone),
                )
                "random" -> randomOutput(params)
                "clipboard" -> TokenOutput(clipboard())
                "choice" -> choiceOutput(variable, params)
                "match" -> nestedMatchOutput(params.string("trigger", "match", "name"), context, depth)
                "counter" -> counterOutput(variable, params)
                "uuid" -> uuidOutput(params)
                "contact" -> contactOutput(variable, params)
                "plugin" -> pluginOutput(variable, params)
                // Shell and script are intentionally unsupported on Android.
                else -> null
            }

            if (output != null && type != "counter" && type != "uuid" && type != "random") {
                context.cachedVariables[variable.name] = output
            }
            output
        } finally {
            context.resolvingVariables.remove(variable.name)
        }
    }

    private fun counterOutput(variable: TemplateVariable, params: JSONObject): TokenOutput {
        val key = params.string("key", "name").ifBlank { variable.name }
        val start = params.optString("start").toLongOrNull() ?: params.optLong("start", 1L)
        val step = params.optString("step").toLongOrNull() ?: params.optLong("step", 1L).let {
            if (it == 0L) 1L else it
        }
        val value = counterProvider?.invoke(key, start, step) ?: synchronized(fallbackCounters) {
            val current = fallbackCounters[key] ?: start
            fallbackCounters[key] = current + step
            current
        }
        val pad = params.optInt("pad", 0).coerceIn(0, 16)
        val prefix = params.string("prefix")
        val formatted = if (pad > 0) value.toString().padStart(pad, '0') else value.toString()
        return TokenOutput(prefix + formatted)
    }

    private fun uuidOutput(params: JSONObject): TokenOutput {
        val uuid = if (random === Random.Default) {
            UUID.randomUUID()
        } else {
            val msb = (random.nextLong() and -0x0000f001L) or 0x4000L
            val lsb = (random.nextLong() and 0x3fffffffffffffffL) or Long.MIN_VALUE
            UUID(msb, lsb)
        }
        val raw = uuid.toString()
        val formatted = when (params.string("format").lowercase(Locale.ROOT)) {
            "short" -> raw.replace("-", "").take(8)
            "compact", "nodash" -> raw.replace("-", "")
            "upper" -> raw.uppercase(Locale.ROOT)
            else -> raw
        }
        return TokenOutput(formatted)
    }

    private fun contactOutput(variable: TemplateVariable, params: JSONObject): TokenOutput? {
        val field = params.string("field", "key", "name").ifBlank { variable.name }
        val direct = params.string(field, "value")
        val resolved = contactResolver(field) ?: direct.takeIf(String::isNotBlank) ?: params.string("default", "fallback")
        return resolved.takeIf(String::isNotBlank)?.let(::TokenOutput)
    }

    private fun pluginOutput(variable: TemplateVariable, params: JSONObject): TokenOutput? {
        val pluginId = params.string("plugin", "provider")
        val key = params.string("key", "var", "action").ifBlank { variable.name }
        val resolved = if (pluginId.isNotBlank()) {
            pluginVariableResolver(pluginId, key, params.toString())
        } else {
            null
        } ?: params.string("fallback", "default").takeIf(String::isNotBlank)
        return resolved?.let(::TokenOutput)
    }

    private fun formFieldOutput(
        variable: TemplateVariable,
        fieldName: String,
        token: String,
        context: RenderContext,
        depth: Int,
    ): TokenOutput? {
        if (depth > MAX_REFERENCE_DEPTH || !context.resolvingVariables.add(variable.name)) return null
        return try {
            for (dependency in variable.dependsOn) {
                val dependencyVariable = context.variables.firstOrNull { it.name == dependency } ?: return null
                if (resolveVariable(dependencyVariable, context, depth + 1) == null) return null
            }

            val rawParams = parseParams(variable.paramsJson)
            val params = if (variable.injectVars) {
                try {
                    expandParams(rawParams, context, depth + 1)
                } catch (_: UnresolvedVariableReference) {
                    return null
                }
            } else {
                rawParams
            }
            val definition = params.optJSONObject("fields")?.optJSONObject(fieldName)
            val choiceVals = definition?.choiceValues().orEmpty()
            val defaultValue = fieldDefault(definition, choiceVals = choiceVals)
            val inputType = fieldInputType(definition)
            val label = "${variable.name}.$fieldName"
            TokenOutput(
                text = defaultValue,
                fields = listOf(
                    TemplateFieldRequest(
                        name = stableFieldName(label),
                        label = label,
                        token = token,
                        defaultValue = defaultValue,
                        end = defaultValue.length,
                        inputType = inputType,
                        options = choiceVals.map(ChoiceValue::label),
                        optionValues = choiceVals.map(ChoiceValue::value),
                        multiline = definition?.optBoolean("multiline") == true,
                    ),
                ),
            )
        } finally {
            context.resolvingVariables.remove(variable.name)
        }
    }

    private fun formLayoutOutput(
        variable: TemplateVariable,
        token: String,
        context: RenderContext,
        depth: Int,
    ): TokenOutput? {
        if (depth > MAX_REFERENCE_DEPTH || !context.resolvingVariables.add(variable.name)) return null
        return try {
            for (dependency in variable.dependsOn) {
                val dependencyVariable = context.variables.firstOrNull { it.name == dependency } ?: return null
                if (resolveVariable(dependencyVariable, context, depth + 1) == null) return null
            }

            val rawParams = parseParams(variable.paramsJson)
            val params = if (variable.injectVars) {
                try {
                    expandParams(rawParams, context, depth + 1)
                } catch (_: UnresolvedVariableReference) {
                    return null
                }
            } else {
                rawParams
            }
            val layout = params.string("layout")
            if (layout.isBlank()) return null

            val fieldsJson = params.optJSONObject("fields")
            val result = StringBuilder()
            val fields = mutableListOf<TemplateFieldRequest>()
            var layoutIndex = 0

            FORM_FIELD_PLACEHOLDER.findAll(layout).forEach { match ->
                result.append(layout, layoutIndex, match.range.first)
                val expression = match.groupValues[1].trim()
                val fieldName = expression.substringBefore('=').trim()
                if (fieldName.isBlank()) {
                    layoutIndex = match.range.last + 1
                    return@forEach
                }
                val inlineDefault = expression.substringAfter('=', "").trim()
                val definition = fieldsJson?.optJSONObject(fieldName)
                val choiceVals = definition?.choiceValues().orEmpty()
                val defaultValue = inlineDefault.ifBlank { fieldDefault(definition, choiceVals = choiceVals) }
                val label = "${variable.name}.$fieldName"
                val start = result.length
                result.append(defaultValue)
                fields += TemplateFieldRequest(
                    name = stableFieldName(label),
                    label = label,
                    token = token,
                    defaultValue = defaultValue,
                    start = start,
                    end = result.length,
                    occurrence = fields.count { it.label == label },
                    inputType = fieldInputType(definition),
                    options = choiceVals.map(ChoiceValue::label),
                    optionValues = choiceVals.map(ChoiceValue::value),
                    multiline = definition?.optBoolean("multiline") == true,
                )
                layoutIndex = match.range.last + 1
            }
            result.append(layout, layoutIndex, layout.length)
            TokenOutput(text = result.toString(), fields = fields)
        } finally {
            context.resolvingVariables.remove(variable.name)
        }
    }

    private fun fieldDefault(
        definition: JSONObject?,
        fallback: String = "",
        choiceVals: List<ChoiceValue> = emptyList(),
    ): String {
        if (definition == null) return fallback
        val explicit = definition.string("default")
        if (explicit.isNotBlank()) return explicit
        return if (
            definition.string("type").lowercase(Locale.ROOT) in setOf("choice", "list") &&
            choiceVals.isNotEmpty()
        ) {
            choiceVals.first().value
        } else {
            fallback
        }
    }

    private fun fieldInputType(definition: JSONObject?): TemplateFieldInputType = when (
        definition?.string("type")?.lowercase(Locale.ROOT)
    ) {
        "choice", "list" -> TemplateFieldInputType.CHOICE
        "date" -> TemplateFieldInputType.DATE
        "time" -> TemplateFieldInputType.TIME
        else -> TemplateFieldInputType.TEXT
    }

    private fun dateOutput(
        pattern: String,
        context: RenderContext,
        offsetSeconds: Long = 0,
        locale: Locale = Locale.getDefault(),
        timezone: ZoneId = context.now.zone,
    ): TokenOutput {
        val value = context.now.plusSeconds(offsetSeconds).withZoneSameInstant(timezone)
        return TokenOutput(format(value, pattern.ifBlank { "yyyy-MM-dd" }, locale))
    }

    private fun randomOutput(params: JSONObject): TokenOutput {
        val choices = ChoiceLists.parseAny(params.opt("choices"))
        if (choices.isNotEmpty()) return TokenOutput(choices[random.nextInt(choices.size)])
        val length = params.optInt("length", DEFAULT_RANDOM_LENGTH).coerceIn(1, MAX_RANDOM_LENGTH)
        val alphabet = params.string("alphabet").ifBlank { ALPHANUMERIC }
        return TokenOutput(randomString(length, alphabet))
    }

    private fun choiceOutput(
        variable: TemplateVariable,
        params: JSONObject,
    ): TokenOutput {
        val choices = params.choiceValues().map {
            ChoiceValue(
                label = it.label,
                value = it.value,
            )
        }
        return choiceValueFieldOutput(variable.name, "{{${variable.name}}}", choices)
    }

    private fun choiceValueFieldOutput(name: String, token: String, choices: List<ChoiceValue>): TokenOutput {
        if (choices.isEmpty()) return TokenOutput("")
        return TokenOutput(
            text = "",
            fields = listOf(
                TemplateFieldRequest(
                    name = stableFieldName(name),
                    label = name,
                    token = token,
                    inputType = TemplateFieldInputType.CHOICE,
                    options = choices.map(ChoiceValue::label),
                    optionValues = choices.map(ChoiceValue::value),
                ),
            ),
        )
    }

    private fun nestedMatchOutput(
        trigger: String,
        context: RenderContext,
        depth: Int,
    ): TokenOutput? {
        val key = trigger.trim()
        if (key.isBlank() || depth >= MAX_REFERENCE_DEPTH) return null
        val cycleKey = key.lowercase(Locale.ROOT)
        if (!context.resolvingMatches.add(cycleKey)) return null
        return try {
            val nested = matchResolver(key) ?: return null
            val selected = TemplateSelector(random).select(nested).text
            val nestedContext = RenderContext(
                variables = (nested.vars + context.globalVariables).distinctBy(TemplateVariable::name),
                globalVariables = context.globalVariables,
                expansionMatch = context.expansionMatch,
                now = context.now,
                resolvingMatches = context.resolvingMatches,
            )
            val rendered = renderInternal(selected, nestedContext, depth + 1)
            TokenOutput(
                text = rendered.text,
                cursorOffset = if (rendered.hasExplicitCursor) rendered.cursorOffset else null,
                hasExplicitCursor = rendered.hasExplicitCursor,
                fields = rendered.fields,
                actions = rendered.actions,
                unresolvedTokens = rendered.unresolvedTokens,
            )
        } finally {
            context.resolvingMatches.remove(cycleKey)
        }
    }

    private fun applyPipes(value: String, pipeChain: String): String {
        var current = value
        pipeChain.split('|').map(String::trim).filter(String::isNotEmpty).forEach { stage ->
            val name = stage.substringBefore(':').lowercase(Locale.ROOT)
            val arg = stage.substringAfter(':', "").trim()
            current = when (name) {
                "upper" -> current.uppercase(Locale.getDefault())
                "lower" -> current.lowercase(Locale.getDefault())
                "trim" -> current.trim()
                "capitalize" -> current.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
                }
                "title" -> buildString(current.length) {
                    var boundary = true
                    current.forEach { c ->
                        if (c.isLetter()) {
                            append(if (boundary) c.titlecaseChar() else c.lowercaseChar())
                            boundary = false
                        } else {
                            append(c)
                            boundary = !(c == '\'' || c == '\u2019' || c.isDigit())
                        }
                    }
                }
                "first_line" -> current.lineSequence().firstOrNull().orEmpty()
                "lines_count" -> current.lines().size.toString()
                "url_encode" -> runCatching {
                    URLEncoder.encode(current, Charsets.UTF_8.name()).replace("+", "%20")
                }.getOrDefault(current)
                "json_escape" -> buildString(current.length + 8) {
                    current.forEach { ch ->
                        when (ch) {
                            '\\' -> append("\\\\")
                            '"' -> append("\\\"")
                            '\n' -> append("\\n")
                            '\r' -> append("\\r")
                            '\t' -> append("\\t")
                            else -> append(ch)
                        }
                    }
                }
                "slug" -> Normalizer.normalize(current, Normalizer.Form.NFD)
                    .replace(Regex("\\p{M}+"), "")
                    .lowercase(Locale.ROOT)
                    .replace(Regex("[^a-z0-9]+"), "-")
                    .trim('-')
                "truncate", "take" -> {
                    val maxLen = arg.toIntOrNull()?.coerceAtLeast(0)
                    if (maxLen != null && current.length > maxLen) current.take(maxLen) else current
                }
                else -> current
            }
        }
        return current
    }

    private fun expandScalar(value: String, context: RenderContext, depth: Int): String {
        if (value.isBlank() || depth > MAX_REFERENCE_DEPTH) return value.unescapeVariableInjections()
        val expanded = VARIABLE_REFERENCE.replace(value) { token ->
            val resolved = resolveReference(
                expression = token.groups[1]?.value.orEmpty(),
                originalToken = token.value,
                context = context,
                depth = depth + 1,
            )?.text ?: throw UnresolvedVariableReference(token.value)
            val pipes = token.groups[4]?.value
            if (pipes.isNullOrBlank()) resolved else applyPipes(resolved, pipes)
        }
        return expanded.unescapeVariableInjections()
    }

    private fun expandParams(value: JSONObject, context: RenderContext, depth: Int): JSONObject = JSONObject().apply {
        value.keys().forEach { key -> put(key, expandParamValue(value.opt(key), context, depth)) }
    }

    private fun expandParamValue(value: Any?, context: RenderContext, depth: Int): Any? = when (value) {
        is String -> expandScalar(value, context, depth)
        is JSONObject -> expandParams(value, context, depth)
        is JSONArray -> JSONArray().apply {
            for (index in 0 until value.length()) put(expandParamValue(value.opt(index), context, depth))
        }
        else -> value
    }

    private fun format(value: ZonedDateTime, pattern: String, locale: Locale): String =
        if (pattern.contains('%')) {
            DateFormatMapper.format(value, pattern, locale)
        } else {
            runCatching {
                value.format(DateTimeFormatter.ofPattern(pattern, locale))
            }.getOrElse { value.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) }
        }

    private fun randomString(length: Int, alphabet: String = ALPHANUMERIC): String {
        val source = alphabet.ifEmpty { ALPHANUMERIC }
        return buildString(length) {
            repeat(length) { append(source[random.nextInt(source.length)]) }
        }
    }

    private fun stableFieldName(label: String): String = label
        .uppercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), "_")
        .trim('_')
        .ifBlank { "FIELD" }

    private fun parseParams(value: String): JSONObject = runCatching { JSONObject(value) }.getOrElse { JSONObject() }

    private class UnresolvedVariableReference(token: String) : RuntimeException(token)

    private data class RenderContext(
        val variables: List<TemplateVariable>,
        val globalVariables: List<TemplateVariable> = emptyList(),
        val expansionMatch: ExpansionMatch?,
        val now: ZonedDateTime,
        val cachedVariables: MutableMap<String, TokenOutput> = mutableMapOf(),
        val resolvingVariables: MutableSet<String> = mutableSetOf(),
        val resolvingMatches: MutableSet<String> = mutableSetOf(),
    )

    private data class TokenOutput(
        val text: String,
        val cursorOffset: Int? = null,
        val hasExplicitCursor: Boolean = false,
        val fields: List<TemplateFieldRequest> = emptyList(),
        val actions: List<TemplateActionRequest> = emptyList(),
        val unresolvedTokens: List<String> = emptyList(),
    )

    private fun JSONObject.string(vararg keys: String): String = keys
        .asSequence()
        .map { optString(it) }
        .firstOrNull(String::isNotBlank)
        .orEmpty()

    private fun JSONObject.locale(): Locale = DateFormatMapper.parsePosixLocale(string("locale"))

    private fun JSONObject.timezone(defaultZone: ZoneId = ZoneId.systemDefault()): ZoneId =
        string("tz", "timezone")
            .takeIf(String::isNotBlank)
            ?.let { raw -> runCatching { ZoneId.of(raw) }.getOrNull() }
            ?: defaultZone

    private fun JSONObject.choiceValues(): List<ChoiceValue> {
        val value = opt("values") ?: opt("choices") ?: return emptyList()
        return when (value) {
            is JSONArray -> buildList(value.length()) {
                for (index in 0 until value.length()) {
                    val item = value.opt(index)
                    if (item is JSONObject) {
                        add(ChoiceValue(item.string("label", "value", "id"), item.string("id", "value", "label")))
                    } else {
                        item?.toString()?.let { add(ChoiceValue(it, it)) }
                    }
                }
            }
            is String -> value.lines().filter(String::isNotBlank).map { ChoiceValue(it, it) }
            else -> emptyList()
        }
    }

    private data class ChoiceValue(val label: String, val value: String)

    companion object {
        private const val DEFAULT_RANDOM_LENGTH = 8
        private const val MAX_RANDOM_LENGTH = 128
        private const val MAX_REFERENCE_DEPTH = 8
        const val MAX_RENDERED_CHARS = 65_536
        private const val CURSOR_MARKER = "$|$"
        private val VARIABLE_REFERENCE = Regex(TEMPLATE_VARIABLE_REFERENCE_PATTERN)
        private val TEMPLATE_TOKEN = Regex("""\$\|\$|$TEMPLATE_VARIABLE_REFERENCE_PATTERN""")
        private const val ALPHANUMERIC = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    }
}
