package dev.diego.expanda.service

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardPasteSupportTest {
    @Test
    fun `substitute replaces markers and adjusts cursor after marker`() {
        val text = "Clipboard: ${CLIPBOARD_PASTE_MARKER}!"
        val (resolved, cursor) = substituteClipboardMarkers(text, cursor = text.length, clipboardText = "hello")
        assertEquals("Clipboard: hello!", resolved)
        assertEquals(resolved.length, cursor)
    }

    @Test
    fun `substitute keeps cursor before marker unchanged`() {
        val text = "Clipboard: $CLIPBOARD_PASTE_MARKER"
        val cursorBefore = "Clipboard: ".length
        val (resolved, cursor) = substituteClipboardMarkers(text, cursor = cursorBefore, clipboardText = "x")
        assertEquals("Clipboard: x", resolved)
        assertEquals(cursorBefore, cursor)
    }

    @Test
    fun `substitute handles multiple markers`() {
        val text = "${CLIPBOARD_PASTE_MARKER} and ${CLIPBOARD_PASTE_MARKER}"
        val (resolved, _) = substituteClipboardMarkers(text, cursor = text.length, clipboardText = "AB")
        assertEquals("AB and AB", resolved)
    }

    @Test
    fun `substitute handles multiple markers with short replacement and adjusts cursor`() {
        val text = "$CLIPBOARD_PASTE_MARKER and $CLIPBOARD_PASTE_MARKER!"
        val (resolved, cursor) = substituteClipboardMarkers(text, cursor = text.length, clipboardText = "x")
        assertEquals("x and x!", resolved)
        assertEquals(resolved.length, cursor)
    }

    @Test
    fun `substitute preserves cursor between markers`() {
        val text = "$CLIPBOARD_PASTE_MARKER|$CLIPBOARD_PASTE_MARKER"
        val midCursor = CLIPBOARD_PASTE_MARKER.length + 1
        val (resolved, cursor) = substituteClipboardMarkers(text, cursor = midCursor, clipboardText = "hello world")
        assertEquals("hello world|hello world", resolved)
        assertEquals("hello world|".length, cursor)
    }

    @Test
    fun `no markers returns text unchanged`() {
        val (resolved, cursor) = substituteClipboardMarkers("plain text", cursor = 5, clipboardText = "x")
        assertEquals("plain text", resolved)
        assertEquals(5, cursor)
    }

    @Test
    fun `paste resolves only the inserted range and keeps suffix and cursor intact`() {
        val prefix = "😊 $CLIPBOARD_PASTE_MARKER "
        val suffix = " unchanged"
        val original = prefix + ";clip" + suffix
        val template = "<$CLIPBOARD_PASTE_MARKER> $CLIPBOARD_PASTE_MARKER"
        val applied = prefix + template + suffix
        val inserted = insertedText(original, applied, prefix.length, prefix.length + 5)
        for (clip in listOf("x", "much longer than the marker 😊", "a\nb")) {
            val (replacement, cursor) = substituteClipboardMarkers(
                inserted, template.indexOf('>'), clip,
            )
            assertEquals("<$clip> $clip", replacement)
            assertEquals("<$clip".length, cursor)
            assertEquals(prefix + "<$clip> $clip" + suffix,
                original.replaceRange(prefix.length, prefix.length + 5, replacement))
        }
    }
}
