package dev.diego.expanda.plugin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.json.JSONArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickNotesStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = Clock.fixed(Instant.parse("2026-12-20T14:05:00Z"), ZoneOffset.UTC)
    private val target = CaptureTargetConfig(id = "daily", name = "Daily", fileNameTemplate = "{year}/{date}.md")
    private val notes = File(context.filesDir, "quick-capture")

    @Before
    fun clean() {
        notes.deleteRecursively()
        QuickCaptureExecutor(context).clearRecent()
    }

    @Test
    fun `saving and undoing leaves the file as it was and survives a restart`() {
        val first = QuickCaptureExecutor(context, clock)
        first.appendNote("one", target).getOrThrow()
        val file = File(notes, "2026/2026-12-20.md")
        assertEquals("- 14:05 one\n", file.readText())

        first.appendNote("two", target).getOrThrow()
        val restarted = QuickCaptureExecutor(context, clock)
        assertEquals(listOf("two", "one"), restarted.recentNotes.value.map { it.text })
        restarted.undo(restarted.recentNotes.value.first()).getOrThrow()
        assertEquals("- 14:05 one\n", file.readText())
        restarted.undo(restarted.recentNotes.value.single()).getOrThrow()
        assertFalse(file.exists())
        assertTrue(restarted.recentNotes.value.isEmpty())
    }

    @Test
    fun `an unreadable file is left untouched and the note can be retried`() {
        val file = File(notes, "2026/2026-12-20.md").apply { parentFile!!.mkdirs() }
        val latin1 = byteArrayOf(0x63, 0x61, 0x66, 0xE9.toByte())
        file.writeBytes(latin1)
        val capture = QuickCaptureExecutor(context, clock)

        assertTrue(capture.appendNote("keep me", target).isFailure)
        assertArrayEquals(latin1, file.readBytes())
        capture.clearSavedFromRecent()
        val failed = capture.recentNotes.value.single()
        assertEquals("keep me", failed.text)

        capture.retry(failed, target.copy(fileNameTemplate = "Other.md")).getOrThrow()
        assertEquals("- 14:05 keep me\n", File(notes, "Other.md").readText())
        assertEquals(null, capture.recentNotes.value.single().error)
    }

    @Test
    fun `a linked folder that cannot be read never falls back to another place`() {
        val capture = QuickCaptureExecutor(context, clock)
        val gone = target.copy(treeUri = "content://missing.provider/tree/root")
        assertTrue(capture.appendNote("x", gone).isFailure)
        assertTrue(capture.listInternalNotes().isEmpty())
        assertEquals("x", capture.recentNotes.value.single().text)
    }

    @Test
    fun `destinations from older versions keep their format`() {
        val old = JSONArray(
            """[{"id":"a","name":"A","treeUri":"","fileNameTemplate":"A.md","appendTimestamp":false},
                {"id":"b","name":"B","treeUri":"content://b","fileNameTemplate":"B.md","appendTimestamp":true}]""",
        )
        val decoded = CaptureTargetJson.decode(old)
        assertEquals(listOf(NoteFormat.LIST, NoteFormat.TIMED_LIST), decoded.map { it.format })
        assertEquals(decoded, CaptureTargetJson.decode(CaptureTargetJson.encode(decoded)))
    }
}
