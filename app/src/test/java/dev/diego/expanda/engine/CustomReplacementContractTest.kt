package dev.diego.expanda.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomReplacementContractTest {
    private val engine = ActionEngine()

    private fun run(text: String, vararg rules: CustomReplacement): ActionOutcome? =
        engine.execute(ActionContext(text, text.length), enabledActionIds = emptySet(), user = UserActions(rules.toList()))

    @Test fun `typing the shortcut replaces every literal match in the whole field`() {
        val rule = CustomReplacement(shortcut = ",r1", find = " ", replace = "%%%%%")
        val outcome = run("a b c,r1", rule)!!
        assertEquals("a%%%%%b%%%%%c", outcome.text)
        assertEquals(outcome.text.length, outcome.selectionStart)
    }

    @Test fun `literal text is replaced everywhere, not only before the caret`() {
        val rule = CustomReplacement(shortcut = ",hm", find = "hola_mundo", replace = "adios_caca")
        val text = "hola_mundo y hola_mundo,hm tras hola_mundo"
        val outcome = engine.execute(ActionContext(text, text.indexOf(",hm") + 3), emptySet(), user = UserActions(listOf(rule)))!!
        assertEquals("adios_caca y adios_caca tras adios_caca", outcome.text)
        assertEquals("adios_caca y adios_caca".length, outcome.selectionStart)
    }

    @Test fun `literal mode treats regex characters and dollar signs as plain text`() {
        val rule = CustomReplacement(shortcut = ",d", find = "a.b", replace = "$1")
        assertEquals("$1 axb", run("a.b axb,d", rule)!!.text)
    }

    @Test fun `regex rules support groups in the replacement`() {
        val rule = CustomReplacement(shortcut = ",sw", find = "(\\w+)@(\\w+)", replace = "$2 at $1", regex = true)
        assertEquals("example at ana", run("ana@example,sw", rule)!!.text)
    }

    @Test fun `ignore case works for literal and regex rules`() {
        val literal = CustomReplacement(shortcut = ",x", find = "hola", replace = "adiós", ignoreCase = true)
        assertEquals("adiós adiós", run("Hola HOLA,x", literal)!!.text)
        val regex = CustomReplacement(shortcut = ",y", find = "ñ+", replace = "n", regex = true, ignoreCase = true)
        assertEquals("anoNo".replace("N", "n"), run("añoÑo,y", regex)!!.text)
    }

    @Test fun `invalid patterns are reported and never run`() {
        val broken = CustomReplacement(shortcut = ",b", find = "(abc", replace = "x", regex = true)
        assertNotNull(broken.validationError())
        assertNull(run("abc,b", broken))
        val badGroup = CustomReplacement(shortcut = ",g", find = "(a)", replace = "$2", regex = true)
        assertNotNull(badGroup.validationError())
    }

    @Test fun `disabled rules do not run`() {
        val rule = CustomReplacement(shortcut = ",r1", find = "a", replace = "b", enabled = false)
        assertNull(run("aaa,r1", rule))
    }

    @Test fun `catastrophic backtracking is stopped instead of freezing typing`() {
        val rule = CustomReplacement(find = "(x+x+)+y", replace = "z", regex = true)
        val started = System.nanoTime()
        val result = rule.apply("x".repeat(64))
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        // The JVM may optimize this pattern; either way the call must return quickly.
        assertTrue("took $elapsedMs ms (result=$result)", elapsedMs < 2_000)
    }

    @Test fun `a regex that never finishes gives up after the time budget`() {
        // Each charAt sleeps, so any regex over this text is slow on every platform.
        val slow = object : CharSequence {
            override val length = 200
            override fun get(index: Int): Char { Thread.sleep(5); return 'a' }
            override fun subSequence(startIndex: Int, endIndex: Int) = "a".repeat(endIndex - startIndex)
            override fun toString() = "a".repeat(length)
        }
        val started = System.nanoTime()
        val result = CustomReplacement(find = "a", replace = "b", regex = true).applyTo(slow)
        assertNull(result)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 1_000)
    }

    @Test fun `custom rules run from the selected-text menu`() {
        val rule = CustomReplacement(find = "_", replace = "-")
        assertEquals("a-b-c", engine.processSelectedText(rule.id, "a_b_c", UserActions(listOf(rule))))
    }

    @Test fun `rules survive a JSON round trip`() {
        val rules = listOf(
            CustomReplacement(name = "Spaces", shortcut = ",r1", find = " ", replace = "%"),
            CustomReplacement(shortcut = ",r2", find = "(\\d+)", replace = "#$1", regex = true, ignoreCase = true, enabled = false),
        )
        assertEquals(rules, CustomReplacement.listFromJson(CustomReplacement.listToJson(rules)))
    }

    @Test fun `suggested shortcuts skip the ones already taken`() {
        assertEquals(",r3", CustomReplacement.suggestShortcut(listOf(",r1", ",r2")))
    }
}
