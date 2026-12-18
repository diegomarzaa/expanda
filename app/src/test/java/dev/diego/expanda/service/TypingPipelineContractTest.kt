package dev.diego.expanda.service

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.text.InputType
import androidx.test.core.app.ApplicationProvider
import dev.diego.expanda.data.AppSettings
import dev.diego.expanda.data.ClipboardMonitor
import dev.diego.expanda.data.MatchOptions
import dev.diego.expanda.data.MatchTrigger
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.TriggerActivation
import dev.diego.expanda.data.TriggerKind
import dev.diego.expanda.engine.ExpansionMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TypingPipelineContractTest {

    @Test
    fun `URL, Date, and Email input types are never misclassified as passwords while real password types are blocked`() {
        val coordinator = ExpansionCoordinator()

        assertTrue(coordinator.isPasswordField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(coordinator.isPasswordField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertTrue(coordinator.isPasswordField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(coordinator.isPasswordField(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertTrue(coordinator.isPasswordField(InputType.TYPE_CLASS_TEXT, nodeIsPassword = true))

        // Critical regression: variation 0x10 collides across URI, Date, and numeric password when class is masked out.
        assertFalse(coordinator.isPasswordField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(coordinator.isPasswordField(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE))
        assertFalse(coordinator.isPasswordField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
    }

    @Test
    fun `lazy clipboard resolution (#6) avoids touching ClipboardManager when match does not use clipboard`() {
        val coordinator = ExpansionCoordinator()
        val staticMatch = TextMatch(
            id = 1L,
            triggers = listOf(MatchTrigger(":hi")),
            replacements = listOf("Hello there"),
        )
        val nestedRoot = TextMatch(
            id = 2L,
            triggers = listOf(MatchTrigger(":wrap")),
            replacements = listOf("Wrap: {{sub}}"),
            vars = listOf(TemplateVariable("sub", "match", """{"trigger":":clipchild"}""")),
        )
        val clipChild = TextMatch(
            id = 3L,
            triggers = listOf(MatchTrigger(":clipchild")),
            replacements = listOf("{{clip}}"),
            vars = listOf(TemplateVariable("clip", "clipboard", "{}")),
        )
        val all = listOf(staticMatch, nestedRoot, clipChild)

        var clipboardCalls = 0
        coordinator.renderMatch(
            expansion = ExpansionMatch(staticMatch, 0, 3, matchedText = ":hi"),
            allMatches = all,
            settings = AppSettings(),
            clipboardProvider = { clipboardCalls++; "SECRET_CLIP" },
        )
        assertEquals(0, clipboardCalls)

        val nestedRendered = coordinator.renderMatch(
            expansion = ExpansionMatch(nestedRoot, 0, 5, matchedText = ":wrap"),
            allMatches = all,
            settings = AppSettings(),
            clipboardProvider = { clipboardCalls++; "PASTE_VAL" },
        )
        assertEquals(1, clipboardCalls)
        assertEquals("Wrap: PASTE_VAL", nestedRendered.text)
    }

    @Test
    fun `ClipboardMonitor ignores EXTRA_IS_SENSITIVE items and suppresses history writes for self-writes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val recorded = mutableListOf<String>()
        val monitor = ClipboardMonitor(context, historyWriter = { recorded += it })
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        // Sensitive clip (password manager copy) must never be stored in history or cached
        val sensitiveClip = ClipData.newPlainText("pw", "SuperSecret123").apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipboardMonitor.EXTRA_IS_SENSITIVE_COMPAT, true)
            }
        }
        cm.setPrimaryClip(sensitiveClip)
        assertNull(monitor.capture(cm))
        assertTrue(recorded.isEmpty())

        // Self-write during ACTION_PASTE must NOT pollute clipboard history
        monitor.markSelfWrite("Expanded text")
        cm.setPrimaryClip(ClipData.newPlainText("Expanda", "Expanded text"))
        assertEquals("Expanded text", monitor.capture(cm))
        assertTrue(recorded.isEmpty())

        // Genuine user clipboard write IS persisted
        cm.setPrimaryClip(ClipData.newPlainText("User", "User copied text"))
        assertEquals("User copied text", monitor.capture(cm))
        assertEquals(listOf("User copied text"), recorded)
    }

    @Test
    fun `suggestion locator (#16) replaces case-insensitive prefix and undo policy (#19) handles delimiter regex undo`() {
        val range = SuggestionApplyLocator.locate("Write to :EM", 12, ":email", browseMode = false, caseSensitive = false)!!
        assertEquals(9, range.start)
        assertEquals(12, range.end)
        assertEquals(":EM", range.matchedText)

        val anchor = SuggestionAnchor("com.notes", 1, null, "ed1", "android.widget.EditText", AnchorGeometry(0, 0, 100, 50))
        val reversible = ReversibleExpansion(
            anchor = anchor,
            appliedText = "Hello Bob! ",
            appliedCursor = 11,
            restoredText = "greet(Bob) ",
            restoredCursor = 10,
            matchId = 7L,
            matchedText = "greet(Bob)",
        )
        assertEquals(ExpansionUndoDecision.Restore, ExpansionUndoPolicy.backspaceDecision(reversible, anchor, "Hello Bob!", 10))
        val regexDelimiterMatch = ExpansionMatch(
            match = TextMatch(
                id = 7L,
                triggers = listOf(MatchTrigger("greet\\(([^)]+)\\)", TriggerKind.REGEX)),
                replacements = listOf("Hello {{1}}!"),
                options = MatchOptions(activation = TriggerActivation.DELIMITER),
            ),
            replaceFrom = 0,
            replaceTo = 11,
            trailingDelimiter = " ",
            matchedText = "greet(Bob)",
        )
        assertTrue(ExpansionUndoPolicy.shouldSuppressDelimiterExpansion(reversible, anchor, "greet(Bob) ", 11, regexDelimiterMatch))
    }

    @Test
    fun `coordinator diagnose explains matches, delimiters, app scope, and redacts password fields`() {
        val coordinator = ExpansionCoordinator()
        val match = TextMatch(
            id = 5L,
            triggers = listOf(MatchTrigger(":work")),
            replacements = listOf("On duty {{d}}"),
            vars = listOf(TemplateVariable("d", "echo", """{"echo":"today"}""")),
            options = MatchOptions(activation = TriggerActivation.DELIMITER),
            includedPackages = setOf("com.slack"),
        )

        val pwDiag = coordinator.diagnose(
            text = "mySecret:work ",
            cursor = 14,
            packageName = "com.slack",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            nodeIsPassword = true,
            settings = AppSettings(),
            matches = listOf(match),
        )
        assertTrue(pwDiag.isSensitiveField)
        assertNull(pwDiag.previewOutput)
        assertNotNull(pwDiag.blockedReason)

        val okDiag = coordinator.diagnose(
            text = "Hi :work ",
            cursor = 9,
            packageName = "com.slack",
            inputType = InputType.TYPE_CLASS_TEXT,
            nodeIsPassword = false,
            settings = AppSettings(),
            matches = listOf(match),
        )
        assertEquals(":work", okDiag.matchedTrigger)
        assertEquals("Hi On duty today ", okDiag.previewOutput)
        assertTrue(okDiag.appScopeNote.contains("com.slack"))
        assertTrue(okDiag.variablesNote.any { it.contains("d (echo)") })

        val caps = DeviceCapabilityInspector.inspect(ApplicationProvider.getApplicationContext())
        assertTrue(caps.apiLevel >= 26)
    }

    @Test
    fun `private clip invalidates a recent public value even with history disabled`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val saved = mutableListOf<String>()
        val monitor = ClipboardMonitor(context, historyEnabled = { false }, historyWriter = { saved += it })
        cm.setPrimaryClip(ClipData.newPlainText("user", "old"))
        assertEquals("old", monitor.resolve(cm))
        cm.setPrimaryClip(ClipData.newPlainText("private", "secret").apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipboardMonitor.EXTRA_IS_SENSITIVE_COMPAT, true)
            }
        })
        assertNull(monitor.resolve(cm))
        assertNull(monitor.cachedText)
        assertTrue(saved.isEmpty())
        assertFalse(withTemporaryClipboard(cm, "temporary", monitor, { error("scheduled") }) {
            error("must not paste")
        })
        assertEquals("secret", cm.primaryClip!!.getItemAt(0).text.toString())
    }

    @Test
    fun `temporary paste restores on failure and never overwrites a newer user copy`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val monitor = ClipboardMonitor(context)
        fun text() = cm.primaryClip!!.getItemAt(0).text.toString()
        lateinit var restore: () -> Unit
        fun attempt(success: Boolean) = withTemporaryClipboard(cm, "replacement", monitor, {
            restore = it
            true
        }) {
            assertTrue(monitor.isSensitiveDescription(cm.primaryClipDescription))
            assertEquals("replacement", text())
            success
        }
        cm.clearPrimaryClip()
        assertFalse(attempt(true))
        assertNull(cm.primaryClip)
        cm.setPrimaryClip(ClipData.newPlainText("user", "original"))
        assertFalse(attempt(false))
        assertEquals("original", text())
        assertTrue(attempt(true))
        restore()
        assertEquals("original", text())
        assertTrue(attempt(true))
        cm.setPrimaryClip(ClipData.newPlainText("new", "replacement"))
        restore()
        assertEquals("new", cm.primaryClipDescription!!.label.toString())
    }
}
