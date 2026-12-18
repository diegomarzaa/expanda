package dev.diego.expanda.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Flow lists of plain or quoted scalars under `triggers`, `search_terms` or `tags` are safe for the
 * visual editor. The visual save rewrites the item, so the snippet must keep working afterwards.
 */
class EspansoFlowTriggersContractTest {
    private val bestRegards = """
        matches:
          - triggers: [":br", ";br"]
            label: "Best regards"
            replace: |
              Best regards,
              ${'$'}|${'$'}
    """.trimIndent() + "\n"

    @Test
    fun `flow triggers stay visually editable`() {
        assertEquals(SourceEditMode.VISUAL, EspansoSourceText.visualEditMode(bestRegards, 0))
    }

    @Test
    fun `visual save of a flow-trigger snippet keeps every trigger and the replacement`() {
        val before = EspansoYamlCodec.decode(bestRegards, importsResolved = true).matches.single()
        assertEquals(listOf(":br", ";br"), before.triggers.map { it.pattern })

        val encoded = EspansoYamlCodec.encodeMatchItems(before).yaml
        val saved = EspansoSourceText.replaceMatch(bestRegards, 0, encoded)
        val after = EspansoYamlCodec.decode(saved, importsResolved = true).matches.single()

        assertEquals(listOf(":br", ";br"), after.triggers.map { it.pattern })
        assertEquals(before.replace, after.replace)
        assertEquals(before.label, after.label)
        assertEquals(SourceEditMode.VISUAL, EspansoSourceText.visualEditMode(saved, 0))
    }

    @Test
    fun `flow search_terms with quoted commas stay visual and round-trip`() {
        val source = "matches:\n  - trigger: \":mail\"\n    replace: \"Hi\"\n    search_terms: [\"mail, email\", office]\n"
        assertEquals(SourceEditMode.VISUAL, EspansoSourceText.visualEditMode(source, 0))
        val decoded = EspansoYamlCodec.decode(source, importsResolved = true).matches.single()
        assertEquals(setOf("mail, email", "office"), decoded.searchTerms)
        val saved = EspansoSourceText.replaceMatch(source, 0, EspansoYamlCodec.encodeMatchItems(decoded).yaml)
        assertEquals(setOf("mail, email", "office"), EspansoYamlCodec.decode(saved, importsResolved = true).matches.single().searchTerms)
    }

    @Test
    fun `nested flow collections and anchors still require Source`() {
        val nested = "matches:\n  - trigger: \":a\"\n    replace: \"x\"\n    vars: [{name: n, type: echo}]\n"
        assertEquals(SourceEditMode.SOURCE_ONLY, EspansoSourceText.visualEditMode(nested, 0))
        val commentedFlow = "matches:\n  - triggers: [\":b\"]  # keep\n    replace: \"x\"\n"
        assertEquals(SourceEditMode.SOURCE_ONLY, EspansoSourceText.visualEditMode(commentedFlow, 0))
    }
}
