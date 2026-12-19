package dev.diego.expanda.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class BuiltInRuleContractTest {
    private val engine = ActionEngine()
    private fun edited(id: String, rule: CustomReplacement) = mapOf(ActionEngine.ruleKey(id) to rule.toJson().toString())

    @Test fun `replacement actions keep their behaviour by default`() {
        assertEquals("a_b_c", engine.processSelectedText("space_underscore", "a b c"))
        assertEquals("hola", engine.processSelectedText("trim_spaces", "  hola \n"))
        assertEquals("a\nb", engine.processSelectedText("delete_blank_lines", "a\n\n  \nb"))
    }

    @Test fun `an edited rule replaces the default, in selection and when typed`() {
        val options = edited("space_underscore", CustomReplacement(find = " ", replace = "__"))
        assertEquals("a__b", engine.processSelectedText("space_underscore", "a b", options))
        val shortcut = ActionEngine.definitions.first { it.id == "space_underscore" }.shortcut
        val typed = "a b$shortcut"
        val outcome = engine.execute(ActionContext(typed, typed.length, options = options), setOf("space_underscore"))!!
        assertEquals("a__b", outcome.text)
    }

    @Test fun `a broken stored rule falls back to the default`() {
        val options = edited("space_dash", CustomReplacement(find = "(", replace = "x", regex = true))
        assertEquals("a-b", engine.processSelectedText("space_dash", "a b", options))
        assertEquals("a-b", engine.processSelectedText("space_dash", "a b", mapOf(ActionEngine.ruleKey("space_dash") to "{nope")))
    }
}

class BuiltInScriptContractTest {
    private val engine = ActionEngine()

    @Test fun `every scriptable built-in ships a JavaScript equivalent`() {
        val dir = java.io.File("src/main/assets/builtin-scripts")
        ActionEngine.SCRIPTABLE_IDS.forEach { id ->
            val file = java.io.File(dir, "$id.js")
            org.junit.Assert.assertTrue("$id.js missing", file.isFile && "function transform(" in file.readText())
        }
    }

    @Test fun `an edited built-in runs the user's script asynchronously`() {
        val options = mapOf(ActionEngine.scriptKey("uppercase") to "function transform(t){return t}")
        val text = "abc,uu"
        val outcome = engine.execute(ActionContext(text, text.length, options = options), setOf("uppercase"))!!
        assertEquals("abc", outcome.text)
        assertEquals(ActionScope.FIELD, outcome.deferred!!.plan.scope)
        assertEquals(null, engine.processSelectedText("uppercase", "abc", options))
    }

    @Test fun `edited calculations still work on the text before the cursor`() {
        val options = mapOf(ActionEngine.scriptKey("math_replace") to "function transform(t){return t}")
        val plan = ActionEngine.planFor("math_replace", UserActions.EMPTY, options)!!
        assertEquals(ActionScope.BEFORE_CURSOR, plan.scope)
        org.junit.Assert.assertTrue(plan.isAsync)
    }

    @Test fun `without an edit built-ins stay native and instant`() {
        assertEquals("ABC", engine.processSelectedText("uppercase", "abc"))
        org.junit.Assert.assertFalse(ActionEngine.planFor("uppercase", UserActions.EMPTY, emptyMap())!!.isAsync)
        org.junit.Assert.assertFalse("space_dash" in ActionEngine.SCRIPTABLE_IDS)
    }
}
