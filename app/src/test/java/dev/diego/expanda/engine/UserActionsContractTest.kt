package dev.diego.expanda.engine

import dev.diego.expanda.engine.script.SandboxScriptRunner
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserActionsContractTest {
    private val engine = ActionEngine()

    /** Stands in for the sandbox: "upper" uppercases, "fail" fails on line 2. */
    private val fakeRunner = ScriptRunner { code, input, _ ->
        when (code) {
            "upper" -> Result.success(input.uppercase())
            "fail" -> Result.failure(ScriptException(ScriptException.Kind.ERROR, "boom", 2))
            else -> Result.success(input)
        }
    }

    private fun typed(text: String, user: UserActions): ActionOutcome? =
        engine.execute(ActionContext(text, text.length), enabledActionIds = emptySet(), user = user)

    @Test fun `scopes cover the field, the caret line or what is before the caret`() {
        val text = "uno\ndos tres\ncuatro"
        val caret = text.indexOf("tres")
        assertEquals("uno\ndos tres\ncuatro", text.substring(ActionScope.FIELD.range(text, caret)))
        assertEquals("dos tres", text.substring(ActionScope.LINE.range(text, caret)))
        assertEquals("uno\ndos ", text.substring(ActionScope.BEFORE_CURSOR.range(text, caret)))
        assertEquals("uno", text.substring(ActionScope.LINE.range(text, 0)))
    }

    @Test fun `a chain runs built-ins and replacements in order`() {
        val dashes = CustomReplacement(find = " ", replace = "-")
        val chain = ActionChain(name = "slug", shortcut = ",br", steps = listOf("url_decode", "lowercase", dashes.id))
        val outcome = typed("Hola%20Mundo Feliz,br", UserActions(listOf(dashes), chains = listOf(chain)))!!
        assertEquals("hola-mundo-feliz", outcome.text)
        assertNull(outcome.deferred)
    }

    @Test fun `a line-scoped action leaves the other lines alone`() {
        val rule = CustomReplacement(shortcut = ",t", find = "(?m)^(.+)$", replace = "- [ ] $1", regex = true, scope = ActionScope.LINE)
        val outcome = typed("Title\nbuy milk,t", UserActions(listOf(rule)))!!
        assertEquals("Title\n- [ ] buy milk", outcome.text)
        assertEquals(outcome.text.length, outcome.selectionStart)
    }

    @Test fun `steps that no longer exist are skipped, chains of only missing steps do nothing`() {
        val chain = ActionChain(name = "x", shortcut = ",x", steps = listOf("gone", "uppercase"))
        assertEquals("ABC", typed("abc,x", UserActions(chains = listOf(chain)))!!.text)
        val empty = ActionChain(name = "y", shortcut = ",y", steps = listOf("gone"))
        assertNull(typed("abc,y", UserActions(chains = listOf(empty))))
    }

    @Test fun `actions with a script are deferred with the shortcut already removed`() = runTest {
        val script = UserScript(name = "Upper", shortcut = ",u", code = "upper", scope = ActionScope.LINE)
        val outcome = typed("one\ntwo,u", UserActions(scripts = listOf(script)))!!
        assertEquals("one\ntwo", outcome.text)
        val deferred = requireNotNull(outcome.deferred)
        assertEquals("two", deferred.baseText.substring(deferred.range.first, deferred.range.last + 1))
        assertEquals(TransformResult.Done("TWO"), deferred.plan.run("two", fakeRunner, "en"))
    }

    @Test fun `a failing script reports which step failed and the line`() = runTest {
        val bad = UserScript(name = "Bad", code = "fail")
        val chain = ActionChain(name = "c", steps = listOf("uppercase", bad.id))
        val plan = ActionEngine.planFor(chain.id, UserActions(scripts = listOf(bad), chains = listOf(chain)), emptyMap())!!
        val result = plan.run("x", fakeRunner, "en") as TransformResult.Failed
        assertEquals(1, result.stepIndex)
        assertEquals(2, result.error?.line)
    }

    @Test fun `selected text runs sync user actions and leaves scripts to the async path`() {
        val rule = CustomReplacement(find = "a", replace = "b")
        val script = UserScript(name = "s", code = "upper")
        val user = UserActions(listOf(rule), listOf(script))
        assertEquals("bbc", engine.processSelectedText(rule.id, "abc", user))
        assertNull(engine.processSelectedText(script.id, "abc", user))
    }

    @Test fun `sharing a chain brings what it uses and survives a round trip`() {
        val rule = CustomReplacement(shortcut = ",r1", find = "a", replace = "b")
        val script = UserScript(name = "s", shortcut = ",j1", code = "upper")
        val unrelated = CustomReplacement(shortcut = ",r2", find = "x", replace = "y")
        val chain = ActionChain(name = "c", shortcut = ",a1", steps = listOf(rule.id, script.id, "lowercase"))
        val user = UserActions(listOf(rule, unrelated), listOf(script), listOf(chain))
        val json = user.subset(listOf(chain.id)).toShareJson().toString()
        assertTrue(UserActions.isShareFile(json))
        assertEquals(UserActions(listOf(rule), listOf(script), listOf(chain)), UserActions.fromShareJson(json))
        assertFalse(UserActions.isShareFile("""{"version":7,"matches":[]}"""))
    }

    @Test fun `importing renames clashing ids, follows them in chains and switches off taken shortcuts`() {
        val mine = CustomReplacement(id = "custom_aaaaaaaa", shortcut = ",r1", find = "a", replace = "b")
        val theirs = mine.copy(find = "q")
        val chain = ActionChain(name = "c", shortcut = ",a1", steps = listOf(theirs.id))
        val result = UserActions(listOf(mine)).merge(UserActions(listOf(theirs), chains = listOf(chain)), otherShortcuts = listOf(",a1"))
        assertEquals(2, result.added)
        assertEquals(2, result.switchedOff)
        val imported = result.actions.replacements.last()
        assertTrue(imported.id != mine.id && !imported.enabled)
        assertEquals(listOf(imported.id), result.actions.chains.single().steps)
        // Importing the same file again adds nothing new for identical items.
        assertEquals(0, UserActions(listOf(mine)).merge(UserActions(listOf(mine)), emptyList()).added)
    }

    @Test fun `the sandbox wrapper passes text as data and decodes results and errors`() {
        val source = SandboxScriptRunner.wrap("function transform(t){return t}", "\"); alert(1); (\"", ScriptContext(ActionScope.FIELD, "es"))
        assertTrue(source.contains("\\\"); alert(1); (\\\""))
        assertEquals("ok", SandboxScriptRunner.decode("""{"v":"ok"}""").getOrNull())
        val error = SandboxScriptRunner.decode("""{"e":"x is not defined","l":3}""").exceptionOrNull() as ScriptException
        assertEquals(3, error.line)
    }
}
