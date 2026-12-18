package dev.diego.expanda.engine

import dev.diego.expanda.data.ESPANSO_WORD_PATTERN
import dev.diego.expanda.data.TEMPLATE_VARIABLE_REFERENCE
import dev.diego.expanda.data.isEspansoWord

data class TemplateTokenSpan(
    val start: Int,
    val endExclusive: Int,
    val token: String,
) {
    val range: IntRange get() = start until endExclusive
}

data class TemplateEditResult(
    val text: String,
    val cursor: Int,
    val replacedRange: IntRange? = null,
)

data class TemplateRewriteResult(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
)

/**
 * Token-aware editing helpers for the Compose match editor.
 *
 * Android's BasicTextField reports ordinary character offsets. These helpers
 * turn a template token into one logical unit for insertion and backspace,
 * preventing Espanso references such as `{{clipboard}}` from being left half-written.
 */
object TemplateTokenEditor {
    private val tokenPattern = Regex("""\$\|\$|${TEMPLATE_VARIABLE_REFERENCE.pattern}""")

    fun insert(
        text: String,
        selectionStart: Int,
        selectionEnd: Int = selectionStart,
        token: String,
    ): TemplateEditResult {
        val normalized = normalizeToken(token)
        val start = minOf(selectionStart, selectionEnd).coerceIn(0, text.length)
        val end = maxOf(selectionStart, selectionEnd).coerceIn(start, text.length)
        val result = text.replaceRange(start, end, normalized)
        return TemplateEditResult(result, start + normalized.length, start until end)
    }

    fun deleteBackward(text: String, cursor: Int, selectionStart: Int = cursor): TemplateEditResult {
        val safeCursor = cursor.coerceIn(0, text.length)
        val safeStart = selectionStart.coerceIn(0, safeCursor)
        if (safeStart != safeCursor) {
            val result = text.removeRange(safeStart, safeCursor)
            return TemplateEditResult(result, safeStart, safeStart until safeCursor)
        }
        val token = tokenBefore(text, safeCursor)
        if (token != null) {
            val result = text.removeRange(token.start, token.endExclusive)
            return TemplateEditResult(result, token.start, token.range)
        }
        if (safeCursor == 0) return TemplateEditResult(text, 0)
        val deleteFrom = Character.offsetByCodePoints(text, safeCursor, -1)
        val result = text.removeRange(deleteFrom, safeCursor)
        return TemplateEditResult(result, deleteFrom, deleteFrom until safeCursor)
    }

    fun deleteForward(text: String, cursor: Int, selectionEnd: Int = cursor): TemplateEditResult {
        val safeCursor = cursor.coerceIn(0, text.length)
        val safeEnd = selectionEnd.coerceIn(safeCursor, text.length)
        if (safeEnd != safeCursor) {
            val result = text.removeRange(safeCursor, safeEnd)
            return TemplateEditResult(result, safeCursor, safeCursor until safeEnd)
        }
        val token = tokenAt(text, safeCursor)
        if (token != null) {
            val result = text.removeRange(token.start, token.endExclusive)
            return TemplateEditResult(result, safeCursor, token.range)
        }
        if (safeCursor == text.length) return TemplateEditResult(text, safeCursor)
        val deleteTo = Character.offsetByCodePoints(text, safeCursor, 1)
        val result = text.removeRange(safeCursor, deleteTo)
        return TemplateEditResult(result, safeCursor, safeCursor until deleteTo)
    }

    fun tokenAt(text: String, offset: Int): TemplateTokenSpan? {
        val safeOffset = offset.coerceIn(0, text.length)
        return tokenPattern.findAll(text).firstOrNull { match ->
            safeOffset in match.range.first..match.range.last && isTemplateToken(match.value)
        }?.let { TemplateTokenSpan(it.range.first, it.range.last + 1, it.value) }
    }

    fun tokenBefore(text: String, offset: Int): TemplateTokenSpan? {
        val safeOffset = offset.coerceIn(0, text.length)
        return tokenPattern.findAll(text).lastOrNull { match ->
            match.range.last + 1 == safeOffset && isTemplateToken(match.value)
        }?.let { TemplateTokenSpan(it.range.first, it.range.last + 1, it.value) }
    }

    /** The token that strictly contains [offset] (the caret is inside it, not at an edge). */
    fun tokenContaining(text: String, offset: Int): TemplateTokenSpan? {
        val safeOffset = offset.coerceIn(0, text.length)
        return tokenPattern.findAll(text).firstOrNull { match ->
            safeOffset > match.range.first && safeOffset < match.range.last + 1 && isTemplateToken(match.value)
        }?.let { TemplateTokenSpan(it.range.first, it.range.last + 1, it.value) }
    }

    /** Returns the owning variable when the caret is on a {{name}} reference. */
    fun variableNameAt(text: String, offset: Int): String? {
        val safeOffset = offset.coerceIn(0, text.length)
        return TEMPLATE_VARIABLE_REFERENCE.findAll(text).firstOrNull { match ->
            safeOffset > match.range.first && safeOffset < match.range.last + 1
        }?.groupValues?.get(2)
    }

    /** Returns a known named regex capture only when the caret is inside it. */
    fun captureReferenceAt(text: String, offset: Int, namedCaptures: Set<String> = emptySet()): TemplateTokenSpan? {
        val safeOffset = offset.coerceIn(0, text.length)
        return TEMPLATE_VARIABLE_REFERENCE.findAll(text).firstOrNull { match ->
            if (safeOffset <= match.range.first || safeOffset >= match.range.last + 1) return@firstOrNull false
            match.groupValues[1] in namedCaptures
        }?.let { TemplateTokenSpan(it.range.first, it.range.last + 1, it.value) }
    }

    /**
     * Renames or removes every reference to one variable while keeping a Compose
     * text selection aligned. Dotted form references and transform pipes keep their suffixes.
     */
    fun rewriteVariableReferences(
        text: String,
        oldName: String,
        newName: String?,
        selectionStart: Int = text.length,
        selectionEnd: Int = selectionStart,
    ): TemplateRewriteResult {
        val pattern = Regex(
            """\{\{\s*${Regex.escape(oldName)}(?:\.($ESPANSO_WORD_PATTERN))?(?:\s*\|\s*([A-Za-z0-9_:|,\s-]+?))?\s*\}\}""",
        )
        val replacements = pattern.findAll(text).map { match ->
            val suffix = match.groupValues[1].takeIf(String::isNotEmpty)?.let { ".$it" }.orEmpty()
            val pipeSuffix = match.groupValues[2].takeIf(String::isNotBlank)?.let { " | ${it.trim()}" }.orEmpty()
            match to newName?.let { "{{$it$suffix$pipeSuffix}}" }.orEmpty()
        }.toList()
        val rewritten = buildString(text.length) {
            var sourceIndex = 0
            replacements.forEach { (match, replacement) ->
                append(text, sourceIndex, match.range.first)
                append(replacement)
                sourceIndex = match.range.last + 1
            }
            append(text, sourceIndex, text.length)
        }
        return TemplateRewriteResult(
            text = rewritten,
            selectionStart = mapOffset(selectionStart, text.length, replacements).coerceIn(0, rewritten.length),
            selectionEnd = mapOffset(selectionEnd, text.length, replacements).coerceIn(0, rewritten.length),
        )
    }

    fun isTemplateToken(value: String): Boolean =
        value == "$|$" || TEMPLATE_VARIABLE_REFERENCE.matches(value)

    /** Every `{{reference}}` and cursor marker in [text], in order of appearance. */
    fun tokensIn(text: String): List<TemplateTokenSpan> =
        tokenPattern.findAll(text)
            .filter { isTemplateToken(it.value) }
            .map { TemplateTokenSpan(it.range.first, it.range.last + 1, it.value) }
            .toList()

    /**
     * Builds the visual form of [text] where each token is drawn as the label returned by
     * [label]. Plain text keeps its characters; tokens shrink to their label.
     */
    fun presentation(
        text: String,
        tokens: List<TemplateTokenSpan>,
        label: (TemplateTokenSpan) -> String,
    ): TokenPresentation {
        val display = StringBuilder()
        val segments = mutableListOf<TokenDisplaySegment>()
        val tokenRanges = mutableListOf<IntRange>()
        var cursor = 0
        tokens.sortedBy { it.start }.forEach { token ->
            if (token.start < cursor) return@forEach
            if (token.start > cursor) {
                val plain = text.substring(cursor, token.start)
                segments += TokenDisplaySegment(cursor, token.start, display.length, display.length + plain.length, false)
                display.append(plain)
            }
            val shown = label(token)
            segments += TokenDisplaySegment(
                token.start,
                token.endExclusive,
                display.length,
                display.length + shown.length,
                true,
            )
            tokenRanges += display.length until display.length + shown.length
            display.append(shown)
            cursor = token.endExclusive
        }
        if (cursor < text.length) {
            val plain = text.substring(cursor)
            segments += TokenDisplaySegment(cursor, text.length, display.length, display.length + plain.length, false)
            display.append(plain)
        }
        return TokenPresentation(display.toString(), TokenOffsetMap(text.length, segments), tokenRanges)
    }

    private fun mapOffset(
        offset: Int,
        textLength: Int,
        replacements: List<Pair<MatchResult, String>>,
    ): Int {
        val safeOffset = offset.coerceIn(0, textLength)
        var accumulatedDelta = 0
        replacements.forEach { (match, replacement) ->
            val start = match.range.first
            val end = match.range.last + 1
            if (safeOffset <= start) return safeOffset + accumulatedDelta
            if (safeOffset < end) return start + accumulatedDelta + replacement.length
            accumulatedDelta += replacement.length - (end - start)
        }
        return safeOffset + accumulatedDelta
    }

    private fun normalizeToken(token: String): String {
        if (token == "\n" || token == "$|$") return token
        val trimmed = token.trim()
        if (TEMPLATE_VARIABLE_REFERENCE.matches(trimmed)) return trimmed
        return if (isEspansoWord(trimmed)) "{{$trimmed}}" else token
    }
}

/** One piece of a template as drawn: plain text or a token shown as its label. */
data class TokenDisplaySegment(
    val originalStart: Int,
    val originalEnd: Int,
    val displayStart: Int,
    val displayEnd: Int,
    val isToken: Boolean,
)

/** The visual text of a template plus the ranges of its tokens inside that text. */
data class TokenPresentation(
    val text: String,
    val offsets: TokenOffsetMap,
    /** Display ranges of the token labels, so they can be styled as one unit. */
    val tokenRanges: List<IntRange>,
)

/**
 * Converts caret offsets between a template and its visual form.
 *
 * Plain text maps one to one. A whole token is one unit: offsets that fall inside a token
 * snap to the nearer end of it, so the caret never rests inside a token in either text.
 */
class TokenOffsetMap internal constructor(
    private val originalLength: Int,
    private val segments: List<TokenDisplaySegment>,
) {
    fun toDisplay(offset: Int): Int {
        val safe = offset.coerceIn(0, originalLength)
        val segment = segments.firstOrNull { safe <= it.originalEnd }
            ?: return segments.lastOrNull()?.displayEnd ?: 0
        return if (!segment.isToken) {
            segment.displayStart + (safe - segment.originalStart)
        } else {
            val mid = segment.originalStart + (segment.originalEnd - segment.originalStart) / 2
            when {
                safe <= segment.originalStart -> segment.displayStart
                safe >= segment.originalEnd -> segment.displayEnd
                safe < mid -> segment.displayStart
                else -> segment.displayEnd
            }
        }
    }

    fun toOriginal(offset: Int): Int {
        val last = segments.lastOrNull() ?: return offset.coerceAtLeast(0)
        val safe = offset.coerceIn(0, last.displayEnd)
        val segment = segments.firstOrNull { safe <= it.displayEnd } ?: last
        return if (!segment.isToken) {
            (segment.originalStart + (safe - segment.displayStart)).coerceIn(segment.originalStart, segment.originalEnd)
        } else {
            // A tap strictly inside a pill resolves to a position inside the token, so the editor
            // can tell "the user touched this variable" apart from placing the caret next to it.
            // The editor then opens the variable and moves the caret to the token end.
            when {
                safe <= segment.displayStart -> segment.originalStart
                safe >= segment.displayEnd -> segment.originalEnd
                else -> segment.originalStart + 1
            }
        }
    }
}
