package dev.diego.expanda.engine

import dev.diego.expanda.data.MatchOptions
import dev.diego.expanda.data.MatchTrigger
import dev.diego.expanda.data.RuntimeCompatibility
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.TriggerActivation
import dev.diego.expanda.data.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchIndexContractTest {
    private val engine = ExpansionEngine()

    @Test
    fun `suffix trie matches exact longest trigger among 2000 snippets`() {
        val snippets = (1..2000).map { idx ->
            TextMatch(
                id = idx.toLong(),
                triggers = listOf(MatchTrigger(":k$idx")),
                replacements = listOf("Value $idx"),
                options = MatchOptions(activation = TriggerActivation.IMMEDIATE),
            )
        } + TextMatch(
            id = 9999L,
            triggers = listOf(MatchTrigger(":k99_alt"), MatchTrigger(":k99_extra")),
            replacements = listOf("Exact long"),
            options = MatchOptions(activation = TriggerActivation.IMMEDIATE),
        )
        val index = MatchIndex(snippets)
        assertEquals(2002, index.literalTriggerCount)

        val shortHit = engine.findMatch("abc :k99", 8, index)
        assertNotNull(shortHit)
        assertEquals("Value 99", shortHit?.match?.replace)

        val longHit = engine.findMatch("abc :k99_extra", 14, index)
        assertNotNull(longHit)
        assertEquals(9999L, longHit?.match?.id)
        assertEquals("Exact long", longHit?.match?.replace)
    }

    @Test
    fun `delimiter triggers preserve delimiter and enforce allowed set`() {
        val match = TextMatch(
            id = 1L,
            triggers = listOf(MatchTrigger("sig")),
            replacements = listOf("Best regards"),
            options = MatchOptions(
                activation = TriggerActivation.DELIMITER,
                delimiters = " .,",
                leftWord = true,
            ),
        )
        val index = MatchIndex(listOf(match))

        assertNull(engine.findMatch("sig", 3, index))
        assertNull(engine.findMatch("sig/", 4, index))
        val hit = engine.findMatch("hi sig.", 7, index)!!
        assertEquals("sig", hit.matchedText)
        assertEquals(".", hit.trailingDelimiter)
        val applied = engine.applyMatch("hi sig.", hit, RenderedTemplate(match.replace, match.replace.length))
        assertEquals("hi Best regards.", applied.text)
    }

    @Test
    fun `package scoping respects includedPackages and excludedPackages`() {
        val notesOnly = TextMatch(
            id = 1L,
            triggers = listOf(MatchTrigger(":n")),
            replacements = listOf("Notes"),
            includedPackages = setOf("com.notes.app"),
        )
        val exceptBank = TextMatch(
            id = 2L,
            triggers = listOf(MatchTrigger(":b")),
            replacements = listOf("Public"),
            excludedPackages = setOf("com.bank.app"),
        )
        val index = MatchIndex(listOf(notesOnly, exceptBank))

        assertNotNull(engine.findMatch(":n", 2, index, "com.notes.app"))
        assertNull(engine.findMatch(":n", 2, index, "com.other.app"))
        assertNull(engine.findMatch(":b", 2, index, "com.bank.app"))
        assertNotNull(engine.findMatch(":b", 2, index, "com.chat.app"))
        assertNull(engine.findMatch(":b", 2, index, "com.chat.app", globallyExcludedPackages = setOf("com.chat.app")))
    }

    @Test
    fun `regex delimiter triggers extract named groups and survive over 128 regex cache eviction`() {
        val regexMatches = (1..150).map { i ->
            TextMatch(
                id = i.toLong(),
                triggers = listOf(MatchTrigger("id$i\\((?P<val>\\d+)\\)", TriggerKind.REGEX)),
                replacements = listOf("Item $i={{val}}"),
                options = MatchOptions(activation = TriggerActivation.DELIMITER, delimiters = " "),
            )
        }
        val index = MatchIndex(regexMatches)
        assertEquals(150, index.regexTriggerCount)

        val firstHit = engine.findMatch("id1(42) ", 8, index)!!
        assertEquals("42", firstHit.namedCaptureGroups["val"])
        assertEquals(" ", firstHit.trailingDelimiter)

        val lastHit = engine.findMatch("id150(7) ", 9, index)!!
        assertEquals("7", lastHit.namedCaptureGroups["val"])

        // Re-check id1 after LRU cache eviction: still compiles and matches faithfully.
        val reHit = engine.findMatch("id1(99) ", 8, index)!!
        assertEquals("99", reHit.namedCaptureGroups["val"])
    }

    @Test
    fun `unicode word boundaries work with surrogate pair emojis and accented characters`() {
        val wordMatch = TextMatch(
            id = 1L,
            triggers = listOf(MatchTrigger("café")),
            replacements = listOf("coffee"),
            options = MatchOptions(leftWord = true, rightWord = true),
        )
        val index = MatchIndex(listOf(wordMatch))

        val emojiPrefix = "\uD83D\uDE00café"
        val hit = engine.findMatch(emojiPrefix, emojiPrefix.length, index)
        assertNotNull(hit)
        assertEquals("coffee", hit?.match?.replace)
    }

    @Test
    fun `diagnostics explain why near-misses failed without altering engine matching`() {
        val disabled = TextMatch(id = 1L, triggers = listOf(MatchTrigger(":off")), replacements = listOf("x"), enabled = false)
        val delimiterPending = TextMatch(
            id = 2L,
            triggers = listOf(MatchTrigger(":wait")),
            replacements = listOf("y"),
            options = MatchOptions(activation = TriggerActivation.DELIMITER),
        )
        val caseMismatch = TextMatch(
            id = 3L,
            triggers = listOf(MatchTrigger(":KEY")),
            replacements = listOf("z"),
            options = MatchOptions(caseSensitive = true),
        )
        val desktopOnly = TextMatch(
            id = 4L,
            triggers = listOf(MatchTrigger(":desk")),
            replacements = listOf("w"),
            runtimeCompatibility = RuntimeCompatibility.DESKTOP_ONLY,
        )
        val all = listOf(disabled, delimiterPending, caseMismatch, desktopOnly)
        val index = MatchIndex(all)

        val d1 = index.diagnose(":off", 4, allMatches = all)
        assertTrue(d1.any { it.match.id == 1L && it.failureReason?.contains("disabled", ignoreCase = true) == true })

        val d2 = index.diagnose(":wait", 5, allMatches = all)
        assertTrue(d2.any { it.match.id == 2L && it.failureReason?.contains("delimiter", ignoreCase = true) == true })

        val d3 = index.diagnose(":key", 4, allMatches = all)
        assertTrue(d3.any { it.match.id == 3L && it.failureReason?.contains("Case-sensitive", ignoreCase = true) == true })

        val d4 = index.diagnose(":desk", 5, allMatches = all)
        assertTrue(d4.any { it.match.id == 4L && it.failureReason?.contains("Desktop-only", ignoreCase = true) == true })
    }
}
