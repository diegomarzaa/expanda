package dev.diego.expanda.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * Contract tests for the action catalog: every documented example must be what the engine
 * really produces, shortcuts must be unique, and the issue-driven actions must keep working.
 */
class ActionCatalogContractTest {
    private val engine = ActionEngine()

    @Test fun `every example has exactly one caret marker in its input`() {
        ActionEngine.definitions.forEach { definition ->
            assertEquals(definition.id, 1, definition.example.input.count { it == '|' })
        }
    }

    @Test fun `every example output is what the engine produces for its typed input`() {
        ActionEngine.definitions.forEach { definition ->
            val context = ActionEngine.exampleContext(definition)
            val outcome = engine.execute(context)
            assertNotNull("${definition.id} must run from its example", outcome)
            if (definition.id == "uuid") {
                assertEquals(definition.id, UUID.fromString(outcome!!.text).toString(), outcome.text)
            } else {
                assertEquals(definition.id, definition.example.output, ActionEngine.preview(outcome!!))
            }
        }
    }

    @Test fun `shortcuts and ids are unique`() {
        val definitions = ActionEngine.definitions
        assertEquals(definitions.size, definitions.map { it.shortcut }.toSet().size)
        assertEquals(definitions.size, definitions.map { it.id }.toSet().size)
    }

    @Test fun `every shortcut is typeable without spaces`() {
        ActionEngine.definitions.forEach { definition ->
            assertTrue(definition.id, definition.shortcut.isNotEmpty() && definition.shortcut.none(Char::isWhitespace))
        }
    }

    @Test fun `underscores become dashes and back from typed shortcuts`() {
        val toDash = "hola_mundo,u-"
        assertEquals("hola-mundo", engine.execute(ActionContext(toDash, toDash.length))?.text)
        val toUnderscore = "hola-mundo,-u"
        assertEquals("hola_mundo", engine.execute(ActionContext(toUnderscore, toUnderscore.length))?.text)
    }

    @Test fun `underscore and dash actions are available from selected text`() {
        assertEquals("a-b-c", engine.processSelectedText("underscore_dash", "a_b_c"))
        assertEquals("a_b_c", engine.processSelectedText("dash_underscore", "a-b-c"))
        val exposed = ActionEngine.definitions.filter { it.supportsSelectedText }.map { it.id }
        assertTrue("underscore_dash" in exposed)
        assertTrue("dash_underscore" in exposed)
    }

    @Test fun `sentence case lowercases the rest of each sentence as issue 11 expects`() {
        val text = "Hello Hello,ss"
        assertEquals("Hello hello", engine.execute(ActionContext(text, text.length))?.text)
    }

    @Test fun `sentence case still works when the text ends with a period`() {
        val text = "Hello Hello.,ss"
        assertEquals("Hello hello.", engine.execute(ActionContext(text, text.length))?.text)
        assertEquals("Hello hello.", engine.processSelectedText("sentence_case", "Hello Hello."))
    }

    @Test fun `sentence case capitalizes after question and exclamation marks`() {
        assertEquals("Hola? Que tal! Bien", engine.processSelectedText("sentence_case", "HOLA? QUE TAL! BIEN"))
    }

    @Test fun `preview marks selections with brackets and cursor-only actions with a caret`() {
        val selected = engine.execute(ActionContext("hola mundo,aa", 13))
        assertEquals("[hola mundo]", selected?.let { ActionEngine.preview(it) })
        val caret = engine.execute(ActionContext("hola,ce", 7))
        assertEquals("hola|", caret?.let { ActionEngine.preview(it) })
        val plain = engine.execute(ActionContext("hola,uu", 7))
        assertEquals("HOLA", plain?.let { ActionEngine.preview(it) })
    }

    @Test fun `disabled actions are not offered by the catalog example run`() {
        val definition = ActionEngine.definitions.first { it.id == "uppercase" }
        val context = ActionEngine.exampleContext(definition)
        assertNull(engine.execute(context, enabledActionIds = emptySet()))
    }
}
