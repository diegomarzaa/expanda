package dev.diego.expanda.data

import androidx.test.core.app.ApplicationProvider
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.engine.UserActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ActionExamplesContractTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun `every example chain turns its test text into something useful`() {
        val chains = ActionExamples.chains(context)
        val user = UserActions(chains = chains)
        val results = chains.associate { chain ->
            chain.id to ActionEngine.planFor(chain.id, user, emptyMap())!!.runNow(chain.sample)
        }
        assertEquals("fix-the-save-button-doesn-t-respond-123", results["chain_ex_branch"])
        assertEquals("- [ ] apples\n- [ ] bread\n- [ ] eggs\n- [ ] milk", results["chain_ex_shopping"])
        assertEquals("This text was pasted from a pdf. It has odd line breaks.\nSecond paragraph.", results["chain_ex_pdf"])
        assertEquals("Iced Café Latte", results["chain_ex_link"])
    }

    @Test fun `example scripts ship their code and test text`() {
        ActionExamples.scripts(context).forEach { script ->
            assertTrue(script.id, "function transform(" in script.code && script.sample.isNotEmpty())
        }
    }

    @Test fun `examples are added once and switched off`() {
        context.getSharedPreferences("action_settings", 0).edit().clear().commit()
        val store = ActionSettingsStore(context)
        val user = store.userActions.value
        assertEquals(4, user.chains.size)
        assertEquals(5, user.scripts.size)
        assertTrue(user.chains.none { it.enabled } && user.scripts.none { it.enabled })
        store.deleteUserAction("chain_ex_pdf")
        assertEquals(3, ActionSettingsStore(context).userActions.value.chains.size)
    }
}
