package dev.diego.expanda.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TokenOffsetMapTest {
    // Original "Hola {{nombre}} y $|$ fin" (25 chars) is shown as "Hola [nombre] y ◆ fin" (21 chars).
    private val text = "Hola {{nombre}} y \$|\$ fin"
    private val presentation = TemplateTokenEditor.presentation(
        text = text,
        tokens = TemplateTokenEditor.tokensIn(text),
    ) { token ->
        if (token.token == "\$|\$") "◆" else "[" + token.token.removePrefix("{{").removeSuffix("}}") + "]"
    }
    private val map = presentation.offsets

    @Test fun `tokens are listed in order and the cursor marker is a token`() {
        val tokens = TemplateTokenEditor.tokensIn(text)
        assertEquals(listOf("{{nombre}}", "\$|\$"), tokens.map { it.token })
        assertEquals(5, tokens[0].start)
        assertEquals(15, tokens[0].endExclusive)
        assertEquals(18, tokens[1].start)
        assertEquals(21, tokens[1].endExclusive)
    }

    @Test fun `each token is drawn as its label and plain text is unchanged`() {
        assertEquals("Hola [nombre] y ◆ fin", presentation.text)
        assertEquals(listOf(5..12, 16..16), presentation.tokenRanges)
    }

    @Test fun `plain text before a token keeps its offsets`() {
        assertEquals(0, map.toDisplay(0))
        assertEquals(4, map.toDisplay(4))
        assertEquals(0, map.toOriginal(0))
        assertEquals(4, map.toOriginal(4))
    }

    @Test fun `token boundaries map to the boundaries of the label`() {
        assertEquals(5, map.toDisplay(5))
        assertEquals(13, map.toDisplay(15))
        assertEquals(5, map.toOriginal(5))
        assertEquals(15, map.toOriginal(13))
        assertEquals(16, map.toDisplay(18))
        assertEquals(17, map.toDisplay(21))
        assertEquals(18, map.toOriginal(16))
        assertEquals(21, map.toOriginal(17))
    }

    @Test fun `offsets inside a token snap to the nearer end`() {
        assertEquals(5, map.toDisplay(6))
        assertEquals(13, map.toDisplay(12))
        assertEquals(17, map.toDisplay(20))
    }

    @Test fun `a tap inside a label lands inside the token so the editor can open it`() {
        // Token occupies original [5, 15); any display position strictly inside the pill maps to
        // the first offset inside the token, which TemplateTokenEditor.tokenContaining detects.
        assertEquals(6, map.toOriginal(6))
        assertEquals(6, map.toOriginal(12))
        assertEquals(5 to 15, TemplateTokenEditor.tokenContaining(text, map.toOriginal(9))!!.let { it.start to it.endExclusive })
    }

    @Test fun `the cursor never rests inside a token in the original text`() {
        for (offset in 0..text.length) {
            val back = map.toOriginal(map.toDisplay(offset))
            assertFalse("offset $offset landed inside a token at $back", back in 6..14 || back in 19..20)
        }
    }

    @Test fun `offsets past the end clamp to the end of the visible text`() {
        assertEquals(presentation.text.length, map.toDisplay(text.length + 10))
        assertEquals(text.length, map.toOriginal(presentation.text.length + 10))
    }

    @Test fun `text without tokens maps one to one`() {
        val plain = TemplateTokenEditor.presentation("abc", emptyList()) { "" }
        assertEquals("abc", plain.text)
        assertEquals(2, plain.offsets.toDisplay(2))
        assertEquals(3, plain.offsets.toOriginal(3))
    }

    @Test fun `a lone cursor marker shows only its icon`() {
        val lone = TemplateTokenEditor.presentation("\$|\$", TemplateTokenEditor.tokensIn("\$|\$")) { "◆" }
        assertEquals("◆", lone.text)
        assertEquals(0, lone.offsets.toDisplay(0))
        assertEquals(1, lone.offsets.toDisplay(2))
        assertEquals(3, lone.offsets.toOriginal(1))
    }
}
