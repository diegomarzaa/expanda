package dev.diego.expanda.service

import dev.diego.expanda.engine.ExpansionMatch

data class ReversibleExpansion(
    val anchor: SuggestionAnchor,
    val appliedText: String,
    val appliedCursor: Int,
    val restoredText: String,
    val restoredCursor: Int,
    val matchId: Long,
    val matchedText: String,
)

sealed interface ExpansionUndoDecision {
    data object Keep : ExpansionUndoDecision
    data object Clear : ExpansionUndoDecision
    data object Restore : ExpansionUndoDecision
}

/** Pure decisions for the one-step, Espanso-style expansion undo. */
object ExpansionUndoPolicy {
    /** matchId used for text actions, which are not snippets. */
    const val ACTION_MATCH_ID = -1L

    /**
     * Undo state for a text action, or null when Backspace has nothing to undo: actions that
     * only remove their shortcut (copy, share, open, move the caret) or leave a selection.
     * Undo brings back exactly what the user had, shortcut included, like a snippet trigger.
     */
    fun forAction(
        anchor: SuggestionAnchor,
        originalText: String,
        originalCursor: Int,
        outcome: dev.diego.expanda.engine.ActionOutcome,
        shortcut: String,
    ): ReversibleExpansion? {
        if (outcome.selectionStart != outcome.selectionEnd) return null
        if (originalCursor !in 0..originalText.length || outcome.text == originalText) return null
        val shortcutStart = originalCursor - shortcut.length
        if (shortcutStart >= 0 && originalText.regionMatches(shortcutStart, shortcut, 0, shortcut.length) &&
            outcome.text == originalText.removeRange(shortcutStart, originalCursor)
        ) {
            return null
        }
        return ReversibleExpansion(
            anchor = anchor,
            appliedText = outcome.text,
            appliedCursor = outcome.selectionStart,
            restoredText = originalText,
            restoredCursor = originalCursor,
            matchId = ACTION_MATCH_ID,
            matchedText = shortcut,
        )
    }

    fun backspaceDecision(
        state: ReversibleExpansion,
        activeAnchor: SuggestionAnchor,
        text: String,
        cursor: Int,
        enabled: Boolean = true,
    ): ExpansionUndoDecision {
        // The setting is off: never restore, and drop any pending undo state.
        if (!enabled) return ExpansionUndoDecision.Clear
        if (!sameEditor(state.anchor, activeAnchor)) {
            return ExpansionUndoDecision.Clear
        }
        // Accessibility may report ACTION_SET_TEXT before its selection update.
        if (text == state.appliedText) return ExpansionUndoDecision.Keep
        if (state.appliedCursor !in 1..state.appliedText.length || cursor !in 0 until state.appliedCursor) {
            return ExpansionUndoDecision.Clear
        }
        // Sending a message empties the field, and the next message may start with the same letter.
        // Only one deleted character is Backspace; anything longer must not bring the trigger back (#21).
        val deletedImmediatelyBeforeCursor = text == state.appliedText.removeRange(cursor, state.appliedCursor) &&
            isOneCharacter(state.appliedText.substring(cursor, state.appliedCursor))
        return if (deletedImmediatelyBeforeCursor) ExpansionUndoDecision.Restore else ExpansionUndoDecision.Clear
    }

    /** One character as the user sees it, so an emoji made of several code units still counts as one. */
    private fun isOneCharacter(text: String): Boolean {
        val characters = java.text.BreakIterator.getCharacterInstance()
        characters.setText(text)
        return characters.next() == text.length
    }

    fun isRestoredText(
        state: ReversibleExpansion,
        activeAnchor: SuggestionAnchor,
        text: String,
    ): Boolean = sameEditor(state.anchor, activeAnchor) && text == state.restoredText

    fun shouldSuppressDelimiterExpansion(
        state: ReversibleExpansion,
        activeAnchor: SuggestionAnchor,
        text: String,
        cursor: Int,
        match: ExpansionMatch,
    ): Boolean {
        if (!sameEditor(state.anchor, activeAnchor)) return false
        val delimiter = match.trailingDelimiter
        if (delimiter.isEmpty() || cursor != state.restoredCursor + delimiter.length) return false
        if (match.match.id != state.matchId || match.matchedText != state.matchedText) return false
        if (state.restoredCursor !in 0..state.restoredText.length) return false
        val expected = state.restoredText.substring(0, state.restoredCursor) +
            delimiter + state.restoredText.substring(state.restoredCursor)
        return text == expected
    }

    private fun sameEditor(expected: SuggestionAnchor, active: SuggestionAnchor): Boolean {
        if (expected.packageName != active.packageName || expected.windowId != active.windowId) return false
        if (!expected.uniqueId.isNullOrBlank() && !active.uniqueId.isNullOrBlank()) {
            return expected.uniqueId == active.uniqueId
        }
        if (!expected.viewId.isNullOrBlank() && !active.viewId.isNullOrBlank()) {
            return expected.viewId == active.viewId && expected.className == active.className
        }
        // Expansion can resize a multiline editor, so geometry is not stable enough
        // for undo. Exact before/after text matching still prevents cross-field restores.
        return expected.className == active.className
    }
}
