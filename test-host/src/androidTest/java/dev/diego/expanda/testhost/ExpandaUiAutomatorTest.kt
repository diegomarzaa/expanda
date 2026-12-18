package dev.diego.expanda.testhost

import android.app.Activity
import android.app.UiAutomation
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.ScrollView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Run on a dedicated English test device with Expanda enabled. Never reset system accessibility. */
@RunWith(AndroidJUnit4::class)
class ExpandaUiAutomatorTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var device: UiDevice
    private lateinit var host: Activity

    companion object {
        private const val EXPANDA = "dev.diego.expanda"
        private const val HOST = "dev.diego.expanda.testhost"
        private const val HELLO = "Hello! Thanks for getting in touch."
        private const val TIMEOUT = 6_000L
    }

    @Before
    fun setUp() {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        device = UiDevice.getInstance(instrumentation)
        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(EXPANDA)) {
            "Install the Expanda debug APK first"
        }
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertTrue(device.wait(Until.hasObject(By.pkg(EXPANDA)), TIMEOUT))
        // Handle fresh and previously initialized installs. Dismiss disclosure instead
        // of following its Continue button into Android accessibility settings.
        val deadline = SystemClock.elapsedRealtime() + 20_000
        var requested = false
        while (SystemClock.elapsedRealtime() < deadline) {
            device.waitForIdle(500)
            val dialog = listOf("Not now", "I've configured it", "Skip", "Continue")
                .firstNotNullOfOrNull { device.findObject(By.text(it)) }
            if (dialog != null) {
                dialog.click()
            } else if (examplesVisible()) {
                break
            } else if (!requested) {
                device.findObject(By.text("Add example snippets"))?.let {
                    it.click()
                    requested = true
                }
            }
            SystemClock.sleep(120)
        }
        check(examplesVisible()) { "Example snippets were not installed" }
        host = instrumentation.startActivitySync(
            Intent().setClassName(HOST, "$HOST.TestHostActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        assertTrue(device.wait(Until.hasObject(By.pkg(HOST)), TIMEOUT))
    }

    // The remove button is below the fold in a lazy list. The example tag remains at the top.
    private fun examplesVisible() = device.hasObject(By.text("examples")) ||
        device.hasObject(By.textContains("#examples")) ||
        device.hasObject(By.text("Remove example snippets"))

    @Test
    fun expansionAndUndoRestoreTheExactTrigger() {
        focus("input_plain")
        type(";hello")
        expect("input_plain", HELLO)
        device.pressKeyCode(KeyEvent.KEYCODE_DEL)
        expect("input_plain", ";hello")
    }

    @Test
    fun multilineUnicodeAndCursor() {
        focus("input_multiline")
        type(";address")
        expect("input_multiline", "Street and number\nCity, postcode\nCountry")
        focus("input_unicode")
        device.pressKeyCode(KeyEvent.KEYCODE_MOVE_END)
        type(";hello")
        expect("input_unicode", "Hola 😊 $HELLO")
        click("btn_clear_all")
        focus("input_multiline")
        type(";follow")
        expect("input_multiline", "Hi ,\n\nJust following up on this.")
        type("Bob")
        expect("input_multiline", "Hi Bob,\n\nJust following up on this.")
    }

    @Test
    fun passwordRemainsLiteralAndUrlExpands() {
        focus("input_password")
        type(";hello")
        device.waitForIdle()
        // Check the synthetic input directly. Accessibility normally exposes only bullets.
        instrumentation.runOnMainSync {
            val password = host.findViewById<EditText>(id("input_password"))
            assertEquals(";hello", password.text.toString())
        }
        focus("input_url")
        type(";hello")
        expect("input_url", HELLO)
    }

    @Test
    fun composeExpansion() {
        scrollToBottom()
        checkNotNull(device.wait(Until.findObject(By.desc("compose_editor")), TIMEOUT)).click()
        type(";hello")
        assertTrue(device.wait(Until.hasObject(By.desc("compose_editor").text(HELLO)), TIMEOUT))
    }

    @Test
    fun webViewExpansion() {
        scrollToBottom()
        val editor = device.wait(Until.findObject(By.descContains("webview_contenteditable")), TIMEOUT)
            ?: checkNotNull(device.findObject(By.textContains("webview_contenteditable")))
        editor.click()
        type(";hello")
        assertTrue(device.wait(Until.hasObject(By.res(HOST, "input_webview").hasDescendant(By.textContains(HELLO))), TIMEOUT))
    }

    @Test
    fun clipboardSelectionAndWindowSwitch() {
        click("btn_copy_clipboard")
        focus("input_plain")
        type(";clip")
        expect("input_plain", "Clipboard: CLIPBOARD_TOKEN_42")
        click("btn_preselect_unicode")
        type(";bye")
        expect("input_unicode", "Prefix See you soon! 🎉")
        click("btn_open_secondary")
        checkNotNull(device.wait(Until.findObject(By.res(HOST, "secondary_input")), TIMEOUT)).click()
        type(";goodbye")
        expect("secondary_input", "See you soon!")
    }

    @Test
    fun choiceMustAppearAndCommit() {
        focus("input_plain")
        type(";priority")
        checkNotNull(device.wait(Until.findObject(By.text("Medium")), TIMEOUT)) {
            "Choice overlay did not appear"
        }.click()
        expect("input_plain", "Priority: Medium")
    }

    private fun id(name: String) = context.resources.getIdentifier(name, "id", HOST)

    private fun scrollToBottom() {
        instrumentation.runOnMainSync {
            val content = host.findViewById<android.view.ViewGroup>(android.R.id.content)
            val scroll = content.getChildAt(0) as ScrollView
            scroll.scrollTo(0, scroll.getChildAt(0).height)
        }
        device.waitForIdle()
    }

    private fun click(name: String) {
        instrumentation.runOnMainSync {
            val target = host.findViewById<View>(id(name))
            target.requestRectangleOnScreen(android.graphics.Rect(0, 0, target.width, target.height), true)
        }
        checkNotNull(device.wait(Until.findObject(By.res(HOST, name)), TIMEOUT)) { "Missing $name" }.click()
    }

    private fun focus(name: String) {
        click(name)
        assertTrue(device.wait(Until.hasObject(By.res(HOST, name).focused(true)), TIMEOUT))
    }

    private fun expect(name: String, text: String) {
        assertTrue("Unexpected text in $name", device.wait(Until.hasObject(By.res(HOST, name).text(text)), TIMEOUT))
    }

    private fun type(value: String) {
        require(value.matches(Regex(";?[a-zA-Z]+")))
        if (value.startsWith(';')) device.pressKeyCode(KeyEvent.KEYCODE_SEMICOLON)
        device.executeShellCommand("input text " + value.removePrefix(";"))
    }
}
