package dev.diego.expanda.engine

import dev.diego.expanda.data.TemplateVariable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Contracts for the variable editor: counter params, unknown-type preservation and caret insertion. */
class EditorContractTest {

    @Test fun `counter draft writes key defaulting to the variable name`() {
        val draft = VariableDraft(
            type = EditableVariableType.COUNTER,
            counterKey = "",
            counterStart = 5L,
            counterStep = 2L,
            counterPad = 3,
            counterPrefix = "A-",
        )
        val updated = draft.toVariable("orden", original = null, injectVars = false)
        val params = VariableParams.parse(updated.paramsJson)

        assertEquals("counter", updated.type)
        assertEquals("orden", params.optString("key"))
        assertEquals(5L, params.optLong("start"))
        assertEquals(2L, params.optLong("step"))
        assertEquals(3, params.optInt("pad"))
        assertEquals("A-", params.optString("prefix"))
    }

    @Test fun `counter preview shows the first three values`() {
        assertEquals(listOf("001", "002", "003"), counterPreview(start = 1L, step = 1L, pad = 3, prefix = ""))
    }

    @Test fun `renderer passes the stored counter key start and step and formats the result`() {
        val seen = mutableListOf<Triple<String, Long, Long>>()
        val renderer = TemplateRenderer(
            clock = TemplateTestSupport.fixedClock,
            counterProvider = { key, start, step ->
                seen += Triple(key, start, step)
                7L
            },
        )
        val variable = TemplateVariable(
            name = "orden",
            type = "counter",
            paramsJson = """{"key":"pedidos","start":5,"step":2,"pad":3,"prefix":"A-"}""",
        )

        val text = renderer.render("{{orden}}", listOf(variable)).text

        assertEquals(listOf(Triple("pedidos", 5L, 2L)), seen)
        assertEquals("A-007", text)
    }

    @Test fun `types the editor does not model are not editable drafts`() {
        assertNull(EditableVariableType.fromType("shell"))
        assertNull(VariableDraft.fromVariable(TemplateVariable("x", "shell", """{"cmd":"ls"}""")))
    }

    @Test fun `round trip keeps keys the editor does not own`() {
        val original = TemplateVariable(
            name = "n",
            type = "counter",
            paramsJson = """{"key":"k","start":1,"x_expanda:foo":"bar","other_tool":"keep"}""",
        )
        val draft = VariableDraft.fromVariable(original)!!

        val updated = draft.toVariable("n", original, injectVars = false)
        val params = VariableParams.parse(updated.paramsJson)

        assertEquals("counter", updated.type)
        assertEquals("k", params.optString("key"))
        assertEquals("bar", params.optString("x_expanda:foo"))
        assertEquals("keep", params.optString("other_tool"))
    }

    @Test fun `token is inserted at the caret`() {
        val result = TemplateTokenEditor.insert("Hola  mundo", selectionStart = 5, token = "{{nombre}}")

        assertEquals("Hola {{nombre}} mundo", result.text)
        assertEquals(5 + "{{nombre}}".length, result.cursor)
    }

    @Test fun `selected text is replaced by the token`() {
        val result = TemplateTokenEditor.insert("abcdef", selectionStart = 1, selectionEnd = 4, token = "{{nombre}}")

        assertEquals("a{{nombre}}ef", result.text)
        assertEquals(1 until 4, result.replacedRange)
    }

    @Test fun `bare word is wrapped in braces when inserted`() {
        assertEquals("x{{nombre}}", TemplateTokenEditor.insert("x", selectionStart = 1, token = "nombre").text)
    }
}
