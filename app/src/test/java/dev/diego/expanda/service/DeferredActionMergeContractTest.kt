package dev.diego.expanda.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeferredActionMergeContractTest {
    // The field held "hello world" (shortcut removed), caret at the end, whole field transformed.
    private val base = "hello world"

    @Test fun `nothing typed meanwhile simply applies the result`() {
        val merged = DeferredActionMerge.merge(base, base.length, base.indices, "HELLO WORLD", 11, base)!!
        assertEquals("HELLO WORLD", merged.text)
        assertEquals(11, merged.cursor)
    }

    @Test fun `text typed while the script ran lands right after the result`() {
        val merged = DeferredActionMerge.merge(base, base.length, base.indices, "HELLO WORLD", 11, "hello world and more")!!
        assertEquals("HELLO WORLD and more", merged.text)
        assertEquals(merged.text.length, merged.cursor)
        assertEquals(" and more", merged.typedAtCaret)
    }

    @Test fun `typing mid-text at the caret goes between the transformed halves`() {
        // Caret after "hello", line scope covers everything.
        val merged = DeferredActionMerge.merge(base, 5, base.indices, "HELLO WORLD", 5, "hello, world")!!
        assertEquals("HELLO, WORLD", merged.text)
        assertEquals(6, merged.cursor)
    }

    @Test fun `edits outside a line scope are kept`() {
        val text = "title\nbody"
        val line = 6 until 10
        // The user added a word to the first line, away from the caret.
        val merged = DeferredActionMerge.merge(text, 10, line, "BODY", 4, "my title\nbody")!!
        assertEquals("my title\nBODY", merged.text)
    }

    @Test fun `changing the transformed text itself drops the result`() {
        assertNull(DeferredActionMerge.merge(base, base.length, base.indices, "HELLO WORLD", 11, "help world"))
    }
}
