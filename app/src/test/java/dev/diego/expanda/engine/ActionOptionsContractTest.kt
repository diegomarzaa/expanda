package dev.diego.expanda.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ActionOptionsContractTest {
    private val engine = ActionEngine()
    private fun pretty(indent: String?) = engine.processSelectedText(
        "json_pretty", """{"a":[1,2],"b":{"c":3}}""", indent?.let { mapOf(ActionEngine.JSON_INDENT.key to it) }.orEmpty(),
    )

    @Test fun `json indent defaults to two spaces`() {
        assertEquals("  ", pretty(null)!!.lines()[1].takeWhile { it == ' ' })
    }

    @Test fun `json indent can be four spaces or tabs`() {
        assertEquals("    ", pretty("4")!!.lines()[1].takeWhile { it == ' ' })
        val tabs = pretty("tab")!!
        assertEquals("\t", tabs.lines()[1].takeWhile { it == '\t' }.take(1))
        assertEquals(false, tabs.lines().any { it.startsWith(" ") })
    }

    @Test fun `an unknown stored value falls back to the default`() {
        assertEquals("  ", pretty("7")!!.lines()[1].takeWhile { it == ' ' })
    }

    @Test fun `typing the shortcut uses the chosen indent`() {
        val text = "[1,2],jp"
        val outcome = engine.execute(
            ActionContext(text, text.length, options = mapOf(ActionEngine.JSON_INDENT.key to "4")),
            setOf("json_pretty"),
        )!!
        assertEquals("[\n    1,\n    2\n]", outcome.text)
    }
}
