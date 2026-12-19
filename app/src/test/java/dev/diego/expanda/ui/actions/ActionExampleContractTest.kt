package dev.diego.expanda.ui.actions

import dev.diego.expanda.engine.ActionCategory
import dev.diego.expanda.engine.ActionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionExampleContractTest {
    @Test fun `no catalog example shows text turning into itself`() {
        ActionEngine.definitions.forEach { definition ->
            val result = definition.runExample()
            if (result is ActionExampleResult.Changes && result.copied == null) {
                assertTrue("${definition.id}: ${result.before} → ${result.after}", result.before != result.after)
            }
        }
    }

    @Test fun `actions that open something show their description instead of an example`() {
        listOf("new_snippet", "share", "clipboard_history", "toggle_suggestions").forEach { id ->
            val definition = ActionEngine.definitions.first { it.id == id }
            assertEquals(id, ActionExampleResult.Opens, definition.runExample())
        }
    }

    @Test fun `copy and cut examples say what goes to the clipboard`() {
        val copy = ActionEngine.definitions.first { it.id == "copy_after" }.runExample()
        assertEquals(ActionExampleResult.Copies(" mundo"), copy)
        val cut = ActionEngine.definitions.first { it.id == "cut_after" }.runExample() as ActionExampleResult.Changes
        assertEquals("hola", cut.after)
        assertEquals(" mundo", cut.copied)
    }

    @Test fun `examples keep the caret visible when the shortcut is typed mid-text`() {
        val cut = ActionEngine.definitions.first { it.id == "cut_after" }.runExample() as ActionExampleResult.Changes
        assertEquals("hola| mundo", cut.before)
        val cursor = ActionEngine.definitions.first { it.category == ActionCategory.CURSOR && it.id == "cursor_start" }
        assertTrue(cursor.runExample() is ActionExampleResult.Changes)
    }
}
