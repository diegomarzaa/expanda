package dev.diego.expanda.data.packs

import dev.diego.expanda.data.ImportConflictStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnippetPackPlannerTest {
    @Test
    fun `triggers the user already has outside the pack are conflicts`() {
        val plan = SnippetPackPlanner.plan(listOf(":a", ":b"), listOf(":b", ":zzz"))
        assertEquals(listOf(":b"), plan.conflictingTriggers)
        assertTrue(plan.needsConfirmation)
    }

    @Test
    fun `comparison ignores case and surrounding spaces`() {
        val plan = SnippetPackPlanner.plan(listOf(":a", " :C "), listOf("  :A ", ":c"))
        assertEquals(listOf(":a", ":C"), plan.triggers)
        assertEquals(listOf(":a", ":C"), plan.conflictingTriggers)
    }

    @Test
    fun `no existing triggers means no confirmation`() {
        val plan = SnippetPackPlanner.plan(listOf(":a"), emptyList())
        assertFalse(plan.needsConfirmation)
    }

    @Test
    fun `duplicate and blank pack triggers are counted once`() {
        val plan = SnippetPackPlanner.plan(listOf(":a", "", ":A", "  "), emptyList())
        assertEquals(listOf(":a"), plan.triggers)
    }

    @Test
    fun `default choice adds only new triggers and maps to the import strategy`() {
        assertEquals(ImportConflictStrategy.SKIP_EXISTING, SnippetPackPlanner.strategyFor(SnippetConflictChoice.ADD_NEW_ONLY))
        assertEquals(ImportConflictStrategy.OVERWRITE_EXISTING, SnippetPackPlanner.strategyFor(SnippetConflictChoice.REPLACE_EXISTING))
        assertEquals(ImportConflictStrategy.KEEP_BOTH, SnippetPackPlanner.strategyFor(SnippetConflictChoice.KEEP_BOTH))
    }
}
