package dev.diego.expanda.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderMoveTest {
    private fun file(path: String, trigger: String) =
        EspansoSourceFile(path, "matches:\n  - trigger: \"$trigger\"\n    replace: x\n")

    private val base = file("base.yml", ":mine")
    private val work = file("work/mail.yml", ":mail")

    @Test
    fun `an empty folder receives every file unchanged`() {
        assertEquals(listOf(base, work), FolderMove.filesToCopy(listOf(base, work), emptyList()))
    }

    @Test
    fun `files without a clash keep their names and existing copies are skipped`() {
        val theirs = file("home.yml", ":home")
        assertEquals(listOf(work), FolderMove.filesToCopy(listOf(base, work), listOf(theirs, base)))
        assertEquals(emptyList<EspansoSourceFile>(), FolderMove.filesToCopy(listOf(base, work), listOf(base, work)))
    }

    @Test
    fun `a clash keeps both versions and moves imported files along`() {
        val shared = file("_shared.yml", ":shared")
        val theirs = listOf(file("base.yml", ":theirs"), shared)
        val copied = FolderMove.filesToCopy(listOf(base, shared, work), theirs)

        assertEquals(listOf("expanda/base.yml", "expanda/_shared.yml", "expanda/work/mail.yml"), copied.map { it.relativePath })
        assertEquals(listOf(base, shared, work).map { it.content }, copied.map { it.content })
    }

    @Test
    fun `retrying after an interrupted copy only adds what is missing`() {
        val theirs = file("base.yml", ":theirs")
        val first = FolderMove.filesToCopy(listOf(base, work), listOf(theirs))
        assertEquals(first.drop(1), FolderMove.filesToCopy(listOf(base, work), listOf(theirs, first.first())))
    }

    @Test
    fun `an older expanda subfolder is not overwritten`() {
        val existing = listOf(file("base.yml", ":theirs"), file("expanda/base.yml", ":old"))
        assertEquals(listOf("expanda-2/base.yml"), FolderMove.filesToCopy(listOf(base), existing).map { it.relativePath })
    }

    @Test
    fun `the empty starter file is not added to a folder in use`() {
        val starter = EspansoSourceFile("base.yml", ExampleSnippets.emptyBaseContent())
        assertEquals(emptyList<EspansoSourceFile>(), FolderMove.filesToCopy(listOf(starter), listOf(base)))
    }
}
