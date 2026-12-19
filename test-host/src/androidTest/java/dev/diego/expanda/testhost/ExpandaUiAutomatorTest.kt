package dev.diego.expanda.testhost

import android.app.Activity
import android.app.UiAutomation
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.webkit.WebView
import android.widget.EditText
import android.widget.ScrollView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.json.JSONTokener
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
        private const val EXPANDA = "dev.diego.expanda.dev"
        private const val HOST = "dev.diego.expanda.testhost"
        private const val HELLO = "Hello! Thanks for getting in touch."
        private const val TIMEOUT = 6_000L
        // Cold starts on a freshly booted CI emulator can take far longer than a text update.
        private const val LAUNCH_TIMEOUT = 30_000L
    }

    @Before
    fun setUp() {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        device = UiDevice.getInstance(instrumentation)
        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(EXPANDA)) {
            "Install the Expanda debug APK first"
        }
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val opened = device.wait(Until.hasObject(By.pkg(EXPANDA)), LAUNCH_TIMEOUT)
        val visible = device.findObjects(By.clazz("android.widget.TextView")).mapNotNull { it.text }.take(6)
        assertTrue("Expanda did not open. ${device.currentPackageName} shows $visible", opened)
        // The disposable emulator loads test-host/fixtures/base.yml before starting Expanda Dev.
        val deadline = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < deadline && !fixtureVisible()) {
            device.waitForIdle(500)
            listOf("Not now", "I've configured it", "Skip", "Continue")
                .firstNotNullOfOrNull { device.findObject(By.text(it)) }?.click()
            SystemClock.sleep(120)
        }
        check(fixtureVisible()) { "Load test-host/fixtures/base.yml in Expanda Dev first" }
        host = instrumentation.startActivitySync(
            Intent().setClassName(HOST, "$HOST.TestHostActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        assertTrue(device.wait(Until.hasObject(By.pkg(HOST)), TIMEOUT))
    }

    private fun fixtureVisible() = device.hasObject(By.textContains(";hello")) ||
        device.hasObject(By.textContains(";address"))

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
        // Compose exposes the label and the editable value on separate nodes.
        val editor = By.clazz(EditText::class.java).hasAncestor(By.desc("compose_host_wrapper"))
        checkNotNull(device.wait(Until.findObject(editor), TIMEOUT)).click()
        type(";hello")
        assertTrue(device.wait(Until.hasObject(editor.text(HELLO)), TIMEOUT))
    }

    @Test
    fun webViewExpansion() {
        scrollToBottom()
        // Chromium can omit aria-label. The first editable in this fixture is contenteditable.
        // Once Chromium's accessibility provider starts, the WebView node drops its Android resource id.
        val web = By.clazz("android.webkit.WebView")
        val fields = By.clazz(EditText::class.java).hasAncestor(web)
        assertTrue(device.wait(Until.hasObject(fields), TIMEOUT))
        val editor = checkNotNull(device.findObjects(fields).minByOrNull { it.visibleBounds.top })
        editor.click()
        type(";hello")
        assertEquals(HELLO, awaitText(HELLO, ::webEditorText))
    }

    @Test
    fun clipboardSelectionAndWindowSwitch() {
        click("btn_copy_clipboard")
        focus("input_plain")
        type(";clip")
        expect("input_plain", "Clipboard: CLIPBOARD_TOKEN_42")
        click("btn_preselect_unicode")
        // The click is asynchronous. Typing early sends the trigger prefix to the previous field.
        expect("input_unicode", "Prefix TOKEN 🎉")
        assertTrue(device.wait(Until.hasObject(By.res(HOST, "input_unicode").focused(true)), TIMEOUT))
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
        val view = host.findViewById<View>(id(name))
        if (view is EditText) {
            assertEquals("Unexpected text in $name", text, awaitText(text) { onMain { view.text.toString() } })
        } else {
            // The secondary screen belongs to another activity.
            assertTrue("Unexpected text in $name", device.wait(Until.hasObject(By.res(HOST, name).text(text)), TIMEOUT))
        }
    }

    /** Read the editor itself: the accessibility tree can be stale or empty right after a replacement. */
    private fun awaitText(expected: String, read: () -> String?): String? {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT
        var actual = read()
        while (actual != expected && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100)
            actual = read()
        }
        return actual
    }

    private fun webEditorText(): String? {
        val result = CompletableFuture<String>()
        onMain {
            host.findViewById<WebView>(id("input_webview"))
                .evaluateJavascript("document.getElementById('ce').innerText", result::complete)
        }
        // Chromium renders the trailing space of a contenteditable as a non-breaking space.
        return (JSONTokener(result.get(5, TimeUnit.SECONDS)).nextValue() as? String)?.replace('\u00a0', ' ')?.trimEnd('\n')
    }

    private fun <T> onMain(block: () -> T): T {
        var value: Result<T>? = null
        instrumentation.runOnMainSync { value = runCatching(block) }
        return checkNotNull(value).getOrThrow()
    }

    private fun type(value: String) {
        require(value.matches(Regex(";?[a-zA-Z]+")))
        if (value.startsWith(';')) device.pressKeyCode(KeyEvent.KEYCODE_SEMICOLON)
        device.executeShellCommand("input text " + value.removePrefix(";"))
    }
}
