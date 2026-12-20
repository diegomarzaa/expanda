package dev.diego.expanda.plugin

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteFormatTest {
    private val now = LocalDateTime.of(2026, 12, 20, 14, 5)

    private fun render(format: String, text: String) = NoteFormat.render(format, text, now)
    private fun insert(existing: String, note: String, placement: NotePlacement, heading: String = "") =
        NoteFormat.insert(existing, note, placement, heading)

    @Test
    fun `tasks and lists stay valid Markdown`() {
        assertEquals("- 14:05 buy bread", render(NoteFormat.TIMED_LIST, " buy bread "))
        assertEquals("- [ ] 14:05 buy bread", render(NoteFormat.TIMED_LIST, "- [ ] buy bread"))
        assertEquals("- [ ] buy bread", render(NoteFormat.TASK, "- buy bread"))
        assertEquals("- [x] done", render(NoteFormat.TASK, "- [x] done"))
        assertEquals("- 14:05 one\n- 14:05 two", render(NoteFormat.TIMED_LIST, "- one\n- two"))
        assertEquals("- 14:05 one\n  two\n\n  three", render(NoteFormat.TIMED_LIST, "one\ntwo\n\nthree"))
        assertEquals("one\ntwo", render(NoteFormat.PARAGRAPH, "one\ntwo"))
    }

    @Test
    fun `the time is not written twice`() {
        assertEquals("- 14:05 call", render(NoteFormat.TIMED_LIST, "14:05 call"))
        assertEquals("- 14:05 call", render(NoteFormat.LIST, "14:05 call"))
    }

    @Test
    fun `custom formats fill tokens but leave the note alone`() {
        assertEquals("> 20/12 {date} #phone", render("> {date:dd/MM} {text} #phone", "{date}"))
        assertEquals("* hi", render("*", "hi"))
        assertTrue(NoteFormat.isValid("{date:dd-MM-yyyy} {week}"))
        assertFalse(NoteFormat.isValid("{date:bogus}"))
        assertEquals("{date:bogus} x", render("{date:bogus} {text}", "x"))
    }

    @Test
    fun `file paths allow subfolders but never leave the folder`() {
        assertEquals("Diary/2026/2026-12-20.md", NoteFormat.filePath("Diary/{year}/{date}.md", now))
        assertEquals("2026-12-20 14-05.md", NoteFormat.filePath("{date} {time}", now))
        assertEquals("etc/passwd.md", NoteFormat.filePath("../../etc/./passwd", now))
        assertEquals("Notes.md", NoteFormat.filePath(" / ", now))
        assertEquals("list.txt", NoteFormat.filePath("list.txt", now))
    }

    @Test
    fun `notes at the end keep the rest of the file as it was`() {
        assertEquals("- a\n", insert("", "- a", NotePlacement.END))
        assertEquals("- a\n- b\n", insert("- a", "- b", NotePlacement.END))
        assertEquals("- a\r\n- b\r\n", insert("- a\r\n", "- b", NotePlacement.END))
        assertEquals("one\n\ntwo\n", insert("one\n", "two", NotePlacement.END))
    }

    @Test
    fun `notes at the start go below the front matter`() {
        assertEquals("---\ntags: x\n---\n- new\n- old\n", insert("---\ntags: x\n---\n- old\n", "- new", NotePlacement.START))
        assertEquals("- new\n\n# Title\n", insert("# Title\n", "- new", NotePlacement.START))
    }

    @Test
    fun `notes under a heading go at the end of its section`() {
        val file = "# Day\n\n## Notes\n- a\n### Sub\nb\n\n## Later\n- z\n"
        assertEquals(
            "# Day\n\n## Notes\n- a\n### Sub\nb\n- new\n\n## Later\n- z\n",
            insert(file, "- new", NotePlacement.HEADING, "## Notes"),
        )
        assertEquals("## Notes\n- new\n\n## Later\n", insert("## Notes\n## Later\n", "- new", NotePlacement.HEADING, "Notes"))
        assertEquals("text\n\n## Notes\n\n- new\n", insert("text", "- new", NotePlacement.HEADING, "Notes"))
        val fenced = "```\n## Notes\n```\n"
        assertEquals("$fenced\n## Notes\n\n- new\n", insert(fenced, "- new", NotePlacement.HEADING, "Notes"))
    }

    @Test
    fun `undo removes only the last copy of the note`() {
        assertEquals("- a\n- b\n", NoteFormat.remove("- a\n- b\n- a\n", "- a"))
        assertEquals("- ab\n", NoteFormat.remove("- ab\n- a", "- a"))
        assertNull(NoteFormat.remove("- ab\n", "- a"))
    }

    @Test
    fun `shared links keep their page title`() {
        assertEquals("[A (b) c](https://x.org/1)", NoteFormat.fromShare(" https://x.org/1 ", "A [b]\nc"))
        assertEquals("see https://x.org", NoteFormat.fromShare("see https://x.org", "Title"))
        assertEquals("https://x.org", NoteFormat.fromShare("https://x.org", null))
    }
}
