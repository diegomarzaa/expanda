package dev.diego.expanda.service

/**
 * Puts the result of a slow (script) action into the field as it is when the result arrives.
 *
 * When the action started, the field held [base] with the caret at [baseCursor], and the action
 * was to replace [range] of it. While the script ran the user may have kept typing. Typing at
 * the caret ends up right after the result, where it would have been had the action been
 * instant; edits before or after the transformed range are kept as they are. If the user
 * changed the transformed text itself, the result no longer applies and [merge] returns null.
 */
object DeferredActionMerge {
    data class Merged(
        val text: String,
        val cursor: Int,
        /** What the user typed at the caret meanwhile, so undo can put it back too. */
        val typedAtCaret: String?,
    )

    fun merge(
        base: String,
        baseCursor: Int,
        range: IntRange,
        result: String,
        resultCursor: Int,
        current: String,
    ): Merged? {
        val start = range.first.coerceIn(0, base.length)
        val end = (range.last + 1).coerceIn(start, base.length)
        val caretInResult = resultCursor.coerceIn(0, result.length)
        val before = base.substring(0, baseCursor)
        val after = base.substring(baseCursor)
        // The usual case: nothing changed, or the user kept typing at the caret.
        if (baseCursor in start..end && current.length >= base.length &&
            current.startsWith(before) && current.endsWith(after)
        ) {
            val typed = current.substring(baseCursor, current.length - after.length)
            val head = base.substring(0, start) + result.substring(0, caretInResult)
            val text = head + typed + result.substring(caretInResult) + base.substring(end)
            return Merged(text, head.length + typed.length, typed)
        }
        // Otherwise only edits outside the transformed range can be kept.
        val segment = base.substring(start, end)
        val prefix = base.substring(0, start)
        val suffix = base.substring(end)
        val shift = current.length - base.length
        return when {
            // Edited after the range: the field still starts with the untouched prefix and segment.
            current.startsWith(prefix + segment) -> {
                val text = prefix + result + current.substring(end)
                Merged(text, start + caretInResult, null)
            }
            // Edited before the range: the segment and suffix are still at the end.
            current.endsWith(segment + suffix) && start + shift >= 0 -> {
                val newStart = start + shift
                val text = current.substring(0, newStart) + result + suffix
                Merged(text, newStart + caretInResult, null)
            }
            else -> null
        }
    }
}
