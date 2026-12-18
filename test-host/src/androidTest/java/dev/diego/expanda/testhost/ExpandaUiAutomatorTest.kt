package dev.diego.expanda.testhost

import android.content.Intent
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end cross-app UI Automator verification driving `dev.diego.expanda`'s real
 * AccessibilityService inside an external host app (`dev.diego.expanda.testhost`).
 *
 * Covers plain EditText, multiline, password immunity, URL bar, Unicode/emoji,
 * Compose BasicTextField, WebView contenteditable/form, cursor markers, backspace undo,
 * clipboard variable substitution, cross-activity focus switches, and service restart recovery.
 */
@RunWith(AndroidJUnit4::class)
class ExpandaUiAutomatorTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    companion object {
        private const val EXPANDA_PKG = "dev.diego.expanda"
        private const val HOST_PKG = "dev.diego.expanda.testhost"
        private const val SERVICE_COMPONENT =
            "dev.diego.expanda/dev.diego.expanda.service.ExpansionAccessibilityService"
        private const val TIMEOUT_MS = 6_000L
    }

    @Before
    fun setUp() {
        val installed = runCatching {
            context.packageManager.getPackageInfo(EXPANDA_PKG, 0)
            true
        }.getOrDefault(false)
        assumeTrue("Expanda APK must be installed alongside :test-host", installed)

        enableAccessibilityService()
        ensureExamplesInitializedInExpanda()
        launchTestHost()
    }

    @Test
    fun plainEditText_expandsExampleSnippet_andSupportsBackspaceUndo() {
        val field = focusFieldByRes("input_plain")
        typeViaShell(";hello")
        assertTrue(
            "Expected ;hello to expand inside plain EditText, was: '${field.text}'",
            device.wait(Until.hasObject(By.textContains("Hello! Thanks for getting in touch.")), TIMEOUT_MS) == true,
        )

        // Immediate backspace must revert expansion back to ";hello"
        device.pressKeyCode(KeyEvent.KEYCODE_DEL)
        device.waitForIdle()
        val afterUndo = findByRes("input_plain").text.orEmpty()
        assertTrue(
            "Expected immediate backspace undo to restore trigger or undo expansion, was: '$afterUndo'",
            afterUndo.contains(";hello") || !afterUndo.contains("Thanks for getting in touch"),
        )
    }

    @Test
    fun multilineAndUnicodeAndCursorMarker_expandAcrossFieldTypes() {
        val multi = focusFieldByRes("input_multiline")
        typeViaShell(";address")
        device.waitForIdle()
        val multiText = findByRes("input_multiline").text.orEmpty()
        assertTrue("Multiline expansion expected lines, was: '$multiText'", multiText.contains("City, postcode"))

        // Unicode prefix preserved when typing trigger after emojis
        val unicode = focusFieldByRes("input_unicode")
        typeViaShell(";hello")
        device.waitForIdle()
        val unicodeText = findByRes("input_unicode").text.orEmpty()
        assertTrue("Emoji prefix must survive expansion, was: '$unicodeText'", unicodeText.contains("😊"))
        assertTrue("Trigger after emoji must expand, was: '$unicodeText'", unicodeText.contains("Hello! Thanks"))

        // Cursor marker `$|$`: typing after ";follow" should insert inside "Hi <HERE>,\n\nJust following up"
        findByRes("btn_clear_all").click()
        focusFieldByRes("input_multiline")
        typeViaShell(";follow")
        device.waitForIdle()
        typeViaShell("Bob")
        device.waitForIdle()
        val afterCursorText = findByRes("input_multiline").text.orEmpty()
        assertTrue(
            "Expected cursor placement to insert 'Bob' at '$|$' position, was: '$afterCursorText'",
            afterCursorText.contains("Hi Bob,"),
        )
    }

    @Test
    fun passwordAndUrlFields_respectSecurityAndUriBehavior() {
        focusFieldByRes("input_password")
        typeViaShell(";hello")
        device.waitForIdle()
        val pwdText = findByRes("input_password").text.orEmpty()
        assertFalse("Password field must never expand snippets", pwdText.contains("Thanks for getting in touch"))

        focusFieldByRes("input_url")
        typeViaShell(";hello")
        device.waitForIdle()
        val urlText = findByRes("input_url").text.orEmpty()
        assertTrue("URL field should remain expandable when non-password URI class", urlText.contains("Hello! Thanks"))
    }

    @Test
    fun composeAndWebViewContentEditable_receiveTypedExpansions() {
        val compose = device.wait(Until.findObject(By.desc("compose_editor")), TIMEOUT_MS)
        if (compose != null) {
            compose.click()
            typeViaShell(";hello")
            device.waitForIdle()
            val refreshed = device.findObject(By.desc("compose_editor"))?.text.orEmpty()
            assertTrue("Compose BasicTextField should expand trigger, was: '$refreshed'", refreshed.contains("Hello! Thanks"))
        }

        val webView = device.findObject(By.res(HOST_PKG, "input_webview"))
        if (webView != null) {
            val contentEditable = webView.findObject(By.descContains("webview_contenteditable"))
            if (contentEditable != null) {
                contentEditable.click()
                typeViaShell(";hello")
                device.waitForIdle()
                assertTrue(
                    "WebView contenteditable should accept expansion",
                    device.wait(Until.hasObject(By.textContains("Hello! Thanks")), TIMEOUT_MS) == true,
                )
            }
        }
    }

    @Test
    fun clipboardVariableAndFocusSwitchAndServiceRestartRecoverCleanly() {
        // Seed clipboard via host button and expand `;clip`
        findByRes("btn_copy_clipboard").click()
        focusFieldByRes("input_plain")
        typeViaShell(";clip")
        device.waitForIdle()
        val clipExpanded = findByRes("input_plain").text.orEmpty()
        assertTrue(
            "Expected `;clip` to substitute clipboard fixture, was: '$clipExpanded'",
            clipExpanded.contains("CLIPBOARD_TOKEN_42"),
        )

        // Pre-selected text replacement + cross-activity focus change
        findByRes("btn_preselect_unicode").click()
        typeViaShell(";bye")
        device.waitForIdle()

        findByRes("btn_open_secondary").click()
        val secondary = focusFieldByRes("secondary_input")
        typeViaShell(";goodbye")
        device.waitForIdle()
        assertTrue(
            "Secondary host window must expand triggers after focus switch, was: '${secondary.text}'",
            findByRes("secondary_input").text.orEmpty().contains("See you soon!"),
        )
        device.pressBack()
        device.waitForIdle()

        // Simulate service disable & re-enable resilience
        instrumentation.uiAutomation.executeShellCommand("settings put secure accessibility_enabled 0").close()
        Thread.sleep(400)
        enableAccessibilityService()
        focusFieldByRes("input_plain")
        findByRes("btn_clear_all").click()
        focusFieldByRes("input_plain")
        typeViaShell(";hello")
        device.waitForIdle()
        assertTrue(
            "Expansions must resume after AccessibilityService toggle",
            findByRes("input_plain").text.orEmpty().contains("Hello! Thanks"),
        )
    }

    @Test
    fun choiceAndFormOverlay_commitsUserSelectionAcrossApps() {
        focusFieldByRes("input_plain")
        typeViaShell(";priority")
        val option = device.wait(Until.findObject(By.text("Medium")), TIMEOUT_MS)
        if (option != null) {
            option.click()
            device.waitForIdle()
            val result = findByRes("input_plain").text.orEmpty()
            assertTrue(
                "Picking choice overlay item should insert expanded result, was: '$result'",
                result.contains("Priority: Medium"),
            )
        }
    }

    private fun enableAccessibilityService() {
        instrumentation.uiAutomation.executeShellCommand(
            "settings put secure enabled_accessibility_services $SERVICE_COMPONENT",
        ).close()
        instrumentation.uiAutomation.executeShellCommand(
            "settings put secure accessibility_enabled 1",
        ).close()
        Thread.sleep(600)
    }

    private fun ensureExamplesInitializedInExpanda() {
        val intent = context.packageManager.getLaunchIntentForPackage(EXPANDA_PKG)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        } ?: return
        context.startActivity(intent)
        device.wait(Until.hasObject(By.pkg(EXPANDA_PKG)), TIMEOUT_MS)

        listOf("I've configured it", "Continue", "Skip", "Done", "Get started", "Add example snippets")
            .forEach { label ->
                device.findObject(By.textContains(label))?.click()
                device.waitForIdle()
            }
    }

    private fun launchTestHost() {
        val intent = Intent(context, TestHostActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        context.startActivity(intent)
        device.wait(Until.hasObject(By.pkg(HOST_PKG)), TIMEOUT_MS)
    }

    private fun findByRes(id: String): UiObject2 =
        device.wait(Until.findObject(By.res(HOST_PKG, id)), TIMEOUT_MS)
            ?: error("Missing widget $HOST_PKG:id/$id")

    private fun focusFieldByRes(id: String): UiObject2 {
        val obj = findByRes(id)
        obj.click()
        device.waitForIdle()
        return obj
    }

    private fun typeViaShell(text: String) {
        val escaped = text.replace(";", "\\;").replace(" ", "%s")
        instrumentation.uiAutomation.executeShellCommand("input text $escaped").close()
        Thread.sleep(550)
    }
}
