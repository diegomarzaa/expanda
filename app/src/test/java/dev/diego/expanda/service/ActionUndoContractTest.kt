package dev.diego.expanda.service

import dev.diego.expanda.engine.ActionContext
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.engine.CustomReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActionUndoContractTest {
    private val anchor = SuggestionAnchor("com.notes", 1, null, "ed1", "android.widget.EditText", AnchorGeometry(0, 0, 100, 50))
    private val engine = ActionEngine()

    private fun undoAfter(text: String, actionId: String, custom: List<CustomReplacement> = emptyList()): Pair<ReversibleExpansion?, String> {
        val outcome = engine.execute(ActionContext(text, text.length), setOf(actionId), user = dev.diego.expanda.engine.UserActions(custom))!!
        return ExpansionUndoPolicy.forAction(anchor, text, text.length, outcome, outcome.definition.shortcut) to outcome.text
    }

    @Test fun `backspace right after a text action restores what was typed, shortcut included`() {
        val (state, applied) = undoAfter("hola mundo,uu", "uppercase")
        assertEquals("HOLA MUNDO", applied)
        val undo = state!!
        // The user presses Backspace: the last character before the caret disappears.
        val afterBackspace = applied.dropLast(1)
        assertEquals(
            ExpansionUndoDecision.Restore,
            ExpansionUndoPolicy.backspaceDecision(undo, anchor, afterBackspace, afterBackspace.length),
        )
        assertEquals("hola mundo,uu", undo.restoredText)
        assertEquals("hola mundo,uu".length, undo.restoredCursor)
    }

    @Test fun `custom replacements can be undone too`() {
        val rule = CustomReplacement(shortcut = ",r1", find = " ", replace = "%")
        val (state, applied) = undoAfter("a b c,r1", rule.id, listOf(rule))
        assertEquals("a%b%c", applied)
        assertEquals("a b c,r1", state!!.restoredText)
    }

    @Test fun `typing anything else drops the undo`() {
        val (state, applied) = undoAfter("hola,uu", "uppercase")
        assertEquals(
            ExpansionUndoDecision.Clear,
            ExpansionUndoPolicy.backspaceDecision(state!!, anchor, applied + "x", applied.length + 1),
        )
    }

    @Test fun `actions that only remove their shortcut or select text have nothing to undo`() {
        assertNull(undoAfter("hola mundo,cc", "copy_all").first)
        assertNull(undoAfter("hola mundo,ce", "cursor_end").first)
        assertNull(undoAfter("hola mundo,aa", "select_all").first)
    }
}
