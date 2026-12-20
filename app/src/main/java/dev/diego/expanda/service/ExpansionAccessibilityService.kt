package dev.diego.expanda.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.annotation.StringRes
import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.Handler
import android.os.Looper
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.BackgroundColorSpan
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Gravity
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.ContextThemeWrapper
import android.view.inputmethod.InputMethodManager
import android.widget.Spinner
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.MainActivity
import dev.diego.expanda.R
import dev.diego.expanda.engine.ActionCategory
import dev.diego.expanda.engine.ActionContext
import dev.diego.expanda.engine.ActionDefinition
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.engine.TransformResult
import dev.diego.expanda.engine.ActionOutcome
import dev.diego.expanda.engine.ActionRequest
import dev.diego.expanda.engine.ExpansionEngine
import dev.diego.expanda.engine.ExpansionMatch
import dev.diego.expanda.engine.RenderedTemplate
import dev.diego.expanda.engine.TemplateFieldInputType
import dev.diego.expanda.engine.TemplateFieldRequest
import dev.diego.expanda.data.AppSettings
import dev.diego.expanda.data.SettingsRepository
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.TemplateSelectionMode
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.SavedNote
import dev.diego.expanda.service.overlay.OverlayViews
import dev.diego.expanda.ui.theme.NativeThemeTokens
import dev.diego.expanda.ui.theme.resolveNativeTheme
import dev.diego.expanda.ui.suggestion.SuggestionOverlaySpec
import dev.diego.expanda.ui.suggestion.SuggestionResizePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

class ExpansionAccessibilityService : AccessibilityService() {
    private sealed interface PopupSuggestion {
        val shortcut: String
        val matchedText: String

        data class TextSnippet(
            val textMatch: TextMatch,
            val suggestionTrigger: String,
            override val matchedText: String,
        ) : PopupSuggestion {
            override val shortcut: String get() = suggestionTrigger
        }

        data class Action(val definition: ActionDefinition, override val matchedText: String) : PopupSuggestion {
            override val shortcut: String get() = definition.shortcut
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app by lazy { application as ExpandaApplication }
    private val repository by lazy { app.matchRepository }
    private val clipboardRepository by lazy { app.clipboardRepository }
    private val settingsRepository by lazy { app.settingsRepository }
    private val actionSettingsStore by lazy { app.actionSettingsStore }
    private val clipboardMonitor by lazy { app.clipboardMonitor }
    private val pluginRegistry by lazy { app.pluginRegistry }
    private val coordinator by lazy {
        ExpansionCoordinator(
            counterProvider = repository::nextCounterValue,
            pluginVariableResolver = pluginRegistry::resolveVariable,
        )
    }
    private val engine get() = coordinator.engine
    private val actionEngine get() = coordinator.actionEngine

    @android.annotation.SuppressLint("NewApi")
    private var accessibilityIme: android.accessibilityservice.InputMethod? = null

    private var lastAppliedText: String? = null
    private var lastAppliedAt = 0L
    private var reversibleExpansion: ReversibleExpansion? = null
    private var suppressedExpansion: ReversibleExpansion? = null
    private var suggestionOverlay: View? = null
    private var suggestionWindowParams: WindowManager.LayoutParams? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var suggestionValidation: Runnable? = null
    private var suggestionAnchor: SuggestionAnchor? = null
    private var formOverlay: View? = null
    private var pendingFormNode: AccessibilityNodeInfo? = null
    private var pendingFormApply: Runnable? = null
    private var activeFieldDialog: Dialog? = null
    /** "Saved to Daily" with its undo and open buttons. */
    private var noteBar: View? = null
    private val noteBarTimeout = Runnable { hideNoteBar() }
    /** Re-docks the open palette when the keyboard window appears, moves or closes. */
    private var overlayKeyboardWatcher: (() -> Unit)? = null
    /** Field and token the user dismissed with the live palette's cancel button. */
    private var liveDismissed: Pair<SuggestionAnchor, String>? = null

    /** Context saved while clipboard overlay / capture reads the clipboard. */
    private var pendingClipboardRetry: PendingClipboardRetry? = null
    private var clipboardOverlay: View? = null
    private var clipboardOverlayTimeout: Runnable? = null

    private data class PendingClipboardRetry(
        val anchor: SuggestionAnchor,
        val packageName: String,
        val settings: AppSettings,
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = WeakReference(this)
        connected.value = true
        clipboardMonitor.start()
        // Connect the script sandbox ahead of time so the first script action is quick.
        if (actionSettingsStore.userActions.value.scripts.any { it.enabled } ||
            actionSettingsStore.options.value.keys.any { it.startsWith("script.") }
        ) {
            app.scriptRunner.warmUp()
        }
        // The system keeps a hidden-keyboard mode across service restarts; never inherit it.
        restorePaletteKeyboard()
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCreateInputMethod(): android.accessibilityservice.InputMethod =
        android.accessibilityservice.InputMethod(this).also { accessibilityIme = it }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) overlayKeyboardWatcher?.invoke()
        try {
            when (event?.eventType) {
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                    cancelSuggestionValidation()
                    handleTextChanged(event)
                }
                AccessibilityEvent.TYPE_VIEW_FOCUSED,
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                -> scheduleSuggestionValidation()
            }
        } catch (failure: RuntimeException) {
            recoverFromEventFailure(failure)
        } catch (failure: LinkageError) {
            recoverFromEventFailure(failure)
        }
    }

    private fun recoverFromEventFailure(failure: Throwable) {
        Log.e(TAG, "Accessibility event failed; keeping the service alive", failure)
        clearExpansionUndo()
        hideSuggestions()
        hideFormOverlay()
    }

    private fun handleTextChanged(event: AccessibilityEvent) {
        val node = event.source
            ?: rootInActiveWindow?.let { root ->
                try { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } finally { root.safeRecycle() }
            }
            ?: return
        try {
            if (!node.isEditable || coordinator.isPasswordField(node.inputType, node.isPassword)) return
            val packageName = event.packageName?.toString()?.takeIf { it.isNotEmpty() }
                ?: node.packageName?.toString().orEmpty()
            if (packageName.isEmpty()) return
            if (packageName == applicationContext.packageName &&
                node.viewIdResourceName != "${applicationContext.packageName}:id/${resources.getResourceEntryName(R.id.expanda_test_input)}"
            ) return
            val settings = settingsRepository.settings.value
            if (!settings.expansionEnabled || settings.isPaused || packageName in settings.globallyExcludedPackages) return

            val text = AccessibilityTextSnapshot.text(
                eventTexts = event.text.firstOrNull(),
                nodeText = node.text,
                showingHint = node.isShowingHintText,
            ) ?: return
            val cursor = AccessibilityTextSnapshot.cursor(
                text = text,
                eventFromIndex = event.fromIndex,
                eventAddedCount = event.addedCount,
                eventRemovedCount = event.removedCount,
                nodeSelectionEnd = node.textSelectionEnd,
            )
            val selectionStart = node.textSelectionStart.takeIf { it in 0..text.length } ?: cursor
            val activeAnchor = createSuggestionAnchor(node, packageName)
            // Turning the setting off discards any pending undo immediately.
            if (!settings.undoExpansionOnBackspace) reversibleExpansion = null
            when (reversibleExpansion?.let {
                ExpansionUndoPolicy.backspaceDecision(
                    it,
                    activeAnchor,
                    text,
                    cursor,
                    enabled = settings.undoExpansionOnBackspace,
                )
            }) {
                ExpansionUndoDecision.Restore -> {
                    val expansion = reversibleExpansion ?: return
                    reversibleExpansion = null
                    hideSuggestions()
                    if (setFieldText(
                            node = node,
                            originalText = text,
                            newText = expansion.restoredText,
                            selectionStart = expansion.restoredCursor,
                            selectionEnd = expansion.restoredCursor,
                            settings = settings,
                        )
                    ) {
                        suppressedExpansion = expansion
                        lastAppliedText = expansion.restoredText
                        lastAppliedAt = SystemClock.elapsedRealtime()
                    } else {
                        suppressedExpansion = null
                    }
                    return
                }
                ExpansionUndoDecision.Clear -> reversibleExpansion = null
                ExpansionUndoDecision.Keep -> return
                null -> Unit
            }
            suppressedExpansion?.let { suppressed ->
                if (ExpansionUndoPolicy.isRestoredText(suppressed, activeAnchor, text)) return
            }
            if (text == lastAppliedText && SystemClock.elapsedRealtime() - lastAppliedAt < REENTRANCY_WINDOW_MS) return

            // Check Command Palette / Inline Search typing triggers (#15)
            val searchTrigger = settings.searchTrigger.trim()
            val paletteTrigger = settings.commandPaletteTrigger.trim()
                .takeIf { pluginRegistry.isEnabled(BuiltInPlugins.COMMAND_PALETTE) }
                .orEmpty()
            val noteTriggers = noteTargets().filter { it.trigger.isNotBlank() }.associateBy { it.trigger.trim() }
            val matchedOverlayTrigger = (listOf(paletteTrigger, searchTrigger) + noteTriggers.keys)
                .filter(String::isNotEmpty)
                .sortedByDescending(String::length)
                .firstOrNull { trig ->
                    cursor >= trig.length && text.regionMatches(cursor - trig.length, trig, 0, trig.length)
                }
            if (matchedOverlayTrigger != null) {
                hideSuggestions()
                val noteTarget = noteTriggers[matchedOverlayTrigger]
                    ?.takeIf { matchedOverlayTrigger != paletteTrigger && matchedOverlayTrigger != searchTrigger }
                if (noteTarget != null) {
                    val from = cursor - matchedOverlayTrigger.length
                    val clean = text.removeRange(from, cursor)
                    if (setFieldText(node, text, clean, from, from, settings)) {
                        lastAppliedText = clean
                        lastAppliedAt = SystemClock.elapsedRealtime()
                    }
                    showQuickNoteOverlay(settings, targetId = noteTarget.id)
                    return
                }
                @Suppress("DEPRECATION")
                showCommandPaletteOverlay(
                    node = AccessibilityNodeInfo.obtain(node),
                    originalText = text,
                    replaceFrom = cursor - matchedOverlayTrigger.length,
                    replaceTo = cursor,
                    packageName = packageName,
                    settings = settings,
                    titleText = if (matchedOverlayTrigger == paletteTrigger) getString(R.string.svc_title_palette)
                    else getString(R.string.svc_title_search),
                )
                return
            }

            val action = actionEngine.execute(
                ActionContext(
                    text = text,
                    cursor = cursor,
                    selectionStart = selectionStart.coerceAtMost(cursor),
                    selectionEnd = cursor,
                    clipboard = readClipboardTextCached(),
                    options = actionSettingsStore.options.value,
                ),
                enabledActionIds = actionSettingsStore.enabledIds.value,
                shortcutOverrides = actionSettingsStore.shortcutOverrides.value,
                user = actionSettingsStore.userActions.value,
            )
            if (action != null) {
                suppressedExpansion = null
                hideSuggestions()
                deliverAction(node, activeAnchor, text, cursor, action, settings)
                return
            }
            val candidates = coordinator.findMatches(text, cursor, repository.matches.value, packageName, settings)
            suppressedExpansion?.let { suppressed ->
                suppressedExpansion = null
                if (candidates.isNotEmpty() && ExpansionUndoPolicy.shouldSuppressDelimiterExpansion(
                        suppressed, activeAnchor, text, cursor, candidates.first(),
                    )
                ) {
                    hideSuggestions()
                    return
                }
            }
            if (candidates.isEmpty()) {
                if (settings.suggestionEnabled) {
                    showSuggestions(node, text, cursor, packageName, settings)
                } else {
                    hideSuggestions()
                }
                return
            }
            if (candidates.size > 1) {
                hideSuggestions()
                @Suppress("DEPRECATION")
                showMatchDisambiguation(
                    AccessibilityNodeInfo.obtain(node),
                    text,
                    candidates,
                    packageName,
                    settings,
                )
                return
            }
            val match = candidates.single()
            hideSuggestions()
            continueExpansion(node, text, match, packageName, settings)
        } finally {
            node.safeRecycle()
        }
    }

    override fun onInterrupt() {
        clearExpansionUndo()
        hideSuggestions()
        hideFormOverlay()
        restorePaletteKeyboard()
    }

    override fun onDestroy() {
        pendingScriptJobs.toList().forEach { it.cancel() }
        hideActionSpinner()
        clearExpansionUndo()
        hideSuggestions()
        hideFormOverlay()
        hideNoteBar()
        restorePaletteKeyboard()
        removeClipboardOverlay()
        accessibilityIme = null
        if (activeService?.get() === this) {
            activeService = null
            connected.value = false
        }
        scope.cancel()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo?.safeRecycle() {
        if (this != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { recycle() }
        }
    }

    private fun showAllSuggestionsForFocusedInput() {
        val root = rootInActiveWindow ?: return
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        try {
            if (focused == null || !focused.isEditable || coordinator.isPasswordField(focused.inputType, focused.isPassword)) return
            val packageName = focused.packageName?.toString().orEmpty()
            if (packageName.isBlank()) return
            val settings = settingsRepository.settings.value
            if (!settings.expansionEnabled || settings.isPaused || packageName in settings.globallyExcludedPackages) return
            val text = editableText(focused)
            val cursor = focused.textSelectionEnd.takeIf { it in 0..text.length } ?: text.length
            showSuggestions(focused, text, cursor, packageName, settings, showAll = true)
        } finally {
            focused.safeRecycle()
            root.safeRecycle()
        }
    }

    private fun editableText(node: AccessibilityNodeInfo): String =
        AccessibilityEditorText.content(node.isShowingHintText, node.text)

    private fun readClipboardTextOrNull(): String? =
        clipboardMonitor.resolve(getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)

    private fun readClipboardText(): String = readClipboardTextOrNull().orEmpty()

    private fun readClipboardTextCached(): String = clipboardMonitor.cachedText.orEmpty()

    private fun renderMatch(
        expansion: ExpansionMatch,
        manualIndex: Int? = null,
    ): RenderedTemplate {
        val usesClipboard = coordinator.requiresClipboard(
            match = expansion.match,
            allMatches = repository.matches.value,
            globalVariables = settingsRepository.settings.value.globalVariables,
        )
        return coordinator.renderMatch(
            expansion = expansion,
            allMatches = repository.matches.value,
            settings = settingsRepository.settings.value,
            clipboardProvider = {
                if (!usesClipboard) "" else (readClipboardTextOrNull() ?: CLIPBOARD_PASTE_MARKER)
            },
            manualIndex = manualIndex,
        )
    }

    // ── Clipboard expansion ─────────────────────────────────────────────

    private fun applyExpansion(
        node: AccessibilityNodeInfo,
        originalText: String,
        match: ExpansionMatch,
        rendered: RenderedTemplate,
        packageName: String,
        settings: AppSettings,
        clipboardCaptureAttempted: Boolean = false,
    ): Boolean {
        if (rendered.unresolvedTokens.isNotEmpty() || !match.match.runsOnAndroid) {
            Log.w(TAG, "Blocked expansion with unresolved tokens or unsupported features")
            return false
        }

        val applied = engine.applyMatch(originalText, match, rendered)
        val inserted = insertedText(originalText, applied.text, match.replaceFrom, match.replaceTo)
        val hasMarkers = inserted.contains(CLIPBOARD_PASTE_MARKER)

        // ── resolve clipboard markers ───────────────────────────────────
        val clipboardText = if (hasMarkers) readClipboardTextOrNull() else null
        Log.d(TAG, "applyExpansion: hasMarkers=$hasMarkers clipboardCaptureAttempted=$clipboardCaptureAttempted clipboardText=${clipboardText?.let { "${it.length}ch" } ?: "null"}")
        if (hasMarkers && clipboardText == null) {
            if (!clipboardCaptureAttempted) launchClipboardCapture(node, packageName, settings)
            // Preserve the trigger if the clipboard is private or still inaccessible.
            return false
        }
        val (output, outputCursor) = if (hasMarkers) {
            substituteClipboardMarkers(inserted, applied.cursor - match.replaceFrom, clipboardText.orEmpty())
        } else {
            inserted to (applied.cursor - match.replaceFrom)
        }
        val noteTarget = noteTargetOf(match.match)
        val saveOnly = match.match.captureOnly && noteTarget != null && output.isNotBlank()
        // Saved before touching the field: what the user wrote must survive even if the app rejects the edit.
        if (saveOnly && noteTarget != null) saveNote(output, noteTarget, settings)
        val replacement = if (saveOnly) "" else output
        val relativeCursor = if (saveOnly) 0 else outputCursor
        val finalText = if (hasMarkers || saveOnly) {
            originalText.replaceRange(match.replaceFrom, match.replaceTo, replacement)
        } else applied.text
        val finalCursor = match.replaceFrom + relativeCursor
        val nativeEditor = isNativeEditText(node)
        val writeSucceeded = if (nativeEditor) {
            writeViaSetText(
                node = node,
                finalText = finalText,
                selectionStart = finalCursor,
                selectionEnd = finalCursor,
            ) || writeViaAccessibilityIme(
                originalText = originalText,
                replaceFrom = match.replaceFrom,
                replaceTo = match.replaceTo,
                replacement = replacement,
                finalCursor = finalCursor,
            ) || (settings.pasteFallbackEnabled && pasteReplacement(
                node, match.replaceFrom, match.replaceTo, replacement, finalCursor,
            ))
        } else {
            writeViaAccessibilityIme(
                originalText = originalText,
                replaceFrom = match.replaceFrom,
                replaceTo = match.replaceTo,
                replacement = replacement,
                finalCursor = finalCursor,
            ) || (settings.pasteFallbackEnabled && pasteReplacement(
                node, match.replaceFrom, match.replaceTo, replacement, finalCursor,
            )) || writeViaSetText(
                node = node,
                finalText = finalText,
                selectionStart = finalCursor,
                selectionEnd = finalCursor,
            )
        }
        if (!writeSucceeded) return false

        // Optional experimental Image Snippet attachment on clipboard
        val imagePath = match.match.imagePath?.takeIf(String::isNotBlank)
        if (imagePath != null && pluginRegistry.isEnabled(BuiltInPlugins.IMAGE_SNIPPETS)) {
            val uri = pluginRegistry.imageStore.copyImageToClipboard(imagePath, match.match.label.ifBlank { match.match.trigger })
            if (uri != null) {
                clipboardMonitor.markSelfWrite(uri.toString())
                showNotice(R.string.svc_image_copied)
            } else {
                showNotice(R.string.svc_image_missing)
            }
        }
        // Optional Quick Capture hook attached to match
        if (noteTarget != null && !saveOnly && replacement.isNotBlank()) saveNote(replacement, noteTarget, settings)

        // ── book-keeping ────────────────────────────────────────────────
        val restoredText = originalText.replaceRange(
            match.replaceFrom, match.replaceTo, match.matchedText,
        )
        // A note that was only saved is undone from its notice; Backspace must not bring the trigger back.
        reversibleExpansion = if (settings.undoExpansionOnBackspace && !saveOnly) {
            ReversibleExpansion(
                anchor = createSuggestionAnchor(node, packageName),
                appliedText = finalText,
                appliedCursor = finalCursor,
                restoredText = restoredText,
                restoredCursor = match.replaceFrom + match.matchedText.length,
                matchId = match.match.id,
                matchedText = match.matchedText,
            )
        } else {
            null
        }
        suppressedExpansion = null
        lastAppliedText = finalText
        lastAppliedAt = SystemClock.elapsedRealtime()
        finishExpansion(match.match, packageName, settings)
        if (rendered.actions.any { it.type == dev.diego.expanda.engine.TemplateActionType.SEND }) {
            val anchor = createSuggestionAnchor(node, packageName)
            mainHandler.postDelayed({
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val editor = findAnchoredEditor(anchor) ?: return@postDelayed
                    try {
                        if (editableText(editor) == finalText) {
                            runCatching {
                                editor.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                            }
                        }
                    } finally {
                        editor.safeRecycle()
                    }
                }
            }, 100L)
        }
        return true
    }

    // ── overlay-based clipboard capture ─────────────────────────────────
    //
    // A 1x1 transparent focusable TYPE_ACCESSIBILITY_OVERLAY window gains
    // input focus (satisfying Android 10+'s clipboard-read check) without
    // collapsing system dialogs or flickering the keyboard. If the overlay
    // cannot gain focus (OEM quirk), we fall back to a transparent activity.

    private fun launchClipboardCapture(
        node: AccessibilityNodeInfo,
        packageName: String,
        settings: AppSettings,
    ) {
        if (pendingClipboardRetry != null) return
        pendingClipboardRetry = PendingClipboardRetry(
            anchor = createSuggestionAnchor(node, packageName),
            packageName = packageName,
            settings = settings,
        )
        Log.d(TAG, "Clipboard capture: starting overlay")
        if (!startClipboardOverlay()) {
            Log.w(TAG, "Clipboard capture: overlay failed, trying activity fallback")
            launchClipboardCaptureActivity()
        }
    }

    private fun startClipboardOverlay(): Boolean {
        removeClipboardOverlay()
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = View(this)
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }

        var handled = false
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && !handled) {
                handled = true
                view.post {
                    val text = clipboardMonitor.capture(
                        getSystemService(CLIPBOARD_SERVICE) as ClipboardManager,
                    )
                    Log.d(TAG, "Overlay clipboard read: ${text?.let { "${it.length} chars" } ?: "null"}")
                    removeClipboardOverlay()
                    mainHandler.postDelayed(::onClipboardCaptureComplete, CLIPBOARD_OVERLAY_SETTLE_MS)
                }
            }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)

        return try {
            wm.addView(view, params)
            clipboardOverlay = view
            val timeout = Runnable {
                if (clipboardOverlay != null) {
                    Log.w(TAG, "Clipboard overlay timeout — falling back to activity")
                    removeClipboardOverlay()
                    launchClipboardCaptureActivity()
                }
            }
            clipboardOverlayTimeout = timeout
            mainHandler.postDelayed(timeout, CLIPBOARD_OVERLAY_TIMEOUT_MS)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Could not add clipboard overlay", t)
            view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
            false
        }
    }

    private fun removeClipboardOverlay() {
        clipboardOverlayTimeout?.let(mainHandler::removeCallbacks)
        clipboardOverlayTimeout = null
        val view = clipboardOverlay ?: return
        clipboardOverlay = null
        runCatching {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(view)
        }
    }

    private fun launchClipboardCaptureActivity() {
        runCatching {
            startActivity(
                Intent(this, ClipboardCaptureActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                },
            )
        }.onFailure {
            Log.w(TAG, "Could not start ClipboardCaptureActivity", it)
            pendingClipboardRetry = null
        }
    }

    private fun onClipboardCaptureComplete() {
        val retry = pendingClipboardRetry ?: return
        pendingClipboardRetry = null
        retryClipboardExpansion(retry, attempt = 0)
    }

    private fun onClipboardCaptureCancel() {
        pendingClipboardRetry = null
    }

    private fun retryClipboardExpansion(retry: PendingClipboardRetry, attempt: Int) {
        Log.d(TAG, "retryClipboardExpansion: attempt=$attempt")
        val node = findAnchoredEditor(retry.anchor)
        if (node == null) {
            if (attempt < CLIPBOARD_RETRY_ATTEMPTS) {
                Log.d(TAG, "retryClipboardExpansion: editor not found, scheduling retry ${attempt + 1}")
                mainHandler.postDelayed({
                    retryClipboardExpansion(retry, attempt + 1)
                }, CLIPBOARD_RETRY_DELAY_MS)
                return
            }
            Log.w(TAG, "Clipboard retry: editor not found after $attempt attempts")
            return
        }
        try {
            val text = editableText(node)
            val cursor = node.textSelectionEnd
                .takeIf { it in 0..text.length } ?: text.length
            val candidates = coordinator.findMatches(
                text, cursor, repository.matches.value, retry.packageName, retry.settings,
            )
            val match = candidates.singleOrNull() ?: return
            val rendered = renderMatch(match)
            applyExpansion(
                node, text, match, rendered,
                retry.packageName, retry.settings,
                clipboardCaptureAttempted = true,
            )
        } finally {
            node.safeRecycle()
        }
    }

    private fun showMatchDisambiguation(
        node: AccessibilityNodeInfo,
        originalText: String,
        candidates: List<ExpansionMatch>,
        packageName: String,
        settings: AppSettings,
    ) {
        hideFormOverlay()
        pendingFormNode = node
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(8))
            addView(ui.title(getString(R.string.svc_choose_snippet)).apply {
                setPadding(dp(6), dp(2), dp(6), dp(8))
            })
        }
        candidates.forEach { expansion ->
            val match = expansion.match
            val title = match.label.ifBlank {
                match.replace.replace('\n', ' ').take(180)
            }
            val row = ui.body(title).apply {
                if (match.label.isNotBlank()) {
                    val preview = match.replace.replace('\n', ' ').take(180)
                    text = "$title\n$preview"
                }
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = ui.surface()
                isClickable = true
                isFocusable = true
                contentDescription = getString(R.string.svc_use_item_cd, title)
                setOnClickListener {
                    formOverlay?.let { overlay -> runCatching { windowManager.removeView(overlay) } }
                    formOverlay = null
                    pendingFormNode = null
                    try {
                        continueExpansion(node, originalText, expansion, packageName, settings)
                    } finally {
                        node.safeRecycle()
                    }
                }
            }
            content.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(6) },
            )
        }
        val footer = overlayCancelFooter(ui) { hideFormOverlay() }
        val bounds = displayBounds(windowManager)
        val maxContentHeight = (bounds.height() * 0.55f).toInt().coerceAtLeast(dp(180))
        val root = buildPickerOverlayRoot(content, footer, candidates.size, maxContentHeight, ui.panel(22), ui)
        val params = overlayDialogParams(windowManager, softInput = false)
        runCatching {
            windowManager.addView(root, params)
            formOverlay = root
        }.onFailure {
            pendingFormNode = null
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    // The caller owns the event node. Each asynchronous picker owns its own copy.
    @Suppress("DEPRECATION")
    private fun continueExpansion(
        node: AccessibilityNodeInfo,
        originalText: String,
        match: ExpansionMatch,
        packageName: String,
        settings: AppSettings,
    ) {
        if (match.match.selectionMode == TemplateSelectionMode.MANUAL && match.match.replacements.size > 1) {
            showTemplateChooser(AccessibilityNodeInfo.obtain(node), originalText, match, packageName, settings)
            return
        }
        val rendered = renderMatch(match)
        if (rendered.requiresInput) {
            showFormOverlay(AccessibilityNodeInfo.obtain(node), originalText, match, rendered, packageName, settings)
            return
        }
        applyExpansion(node, originalText, match, rendered, packageName, settings)
    }

    private fun showTemplateChooser(
        node: AccessibilityNodeInfo,
        originalText: String,
        match: ExpansionMatch,
        packageName: String,
        settings: AppSettings,
    ) {
        hideFormOverlay()
        pendingFormNode = node
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(8))
            addView(ui.title(getString(R.string.svc_choose_replacement)).apply {
                setPadding(dp(6), dp(2), dp(6), dp(8))
            })
        }
        match.match.replacements.forEachIndexed { index, template ->
            list.addView(ui.body("${index + 1}. ${template.replace('\n', ' ').take(180)}").apply {
                this.text = "${index + 1}. ${template.replace('\n', ' ').take(180)}"
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = ui.surface()
                isClickable = true
                isFocusable = true
                contentDescription = getString(R.string.svc_use_replacement_cd, index + 1)
                setOnClickListener {
                    val rendered = renderMatch(match, index)
                    formOverlay?.let { overlay -> runCatching { windowManager.removeView(overlay) } }
                    formOverlay = null
                    pendingFormNode = null
                    if (rendered.requiresInput) {
                        showFormOverlay(node, originalText, match, rendered, packageName, settings)
                    } else {
                        try {
                            applyExpansion(node, originalText, match, rendered, packageName, settings)
                        } finally {
                            @Suppress("DEPRECATION")
                            node.recycle()
                        }
                    }
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            })
        }
        val footer = overlayCancelFooter(ui) { hideFormOverlay() }
        val bounds = displayBounds(windowManager)
        val maxContentHeight = (bounds.height() * 0.55f).toInt().coerceAtLeast(dp(180))
        val root = buildPickerOverlayRoot(list, footer, match.match.replacements.size, maxContentHeight, ui.panel(22), ui)
        val params = overlayDialogParams(windowManager, softInput = false)
        runCatching {
            windowManager.addView(root, params)
            formOverlay = root
            pendingFormNode = node
        }.onFailure {
            pendingFormNode = null
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    private fun showFormOverlay(
        node: AccessibilityNodeInfo,
        originalText: String,
        match: ExpansionMatch,
        rendered: RenderedTemplate,
        packageName: String,
        settings: AppSettings,
    ) {
        hideFormOverlay()
        pendingFormNode = node
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        val fields = rendered.fields.distinctBy { it.name }
        if (fields.size == 1 && fields.single().inputType == TemplateFieldInputType.CHOICE) {
            showChoiceOverlay(node, originalText, match, rendered, packageName, settings, fields.single())
            return
        }
        val valueReaders = linkedMapOf<String, () -> String>()
        var firstTextInput: EditText? = null
        val formScroll = BoundedScrollView(this, 0)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(12))
            addView(ui.title(getString(R.string.svc_complete_snippet)).apply {
                setPadding(0, 0, 0, dp(12))
            })
        }
        var previewIndex = 0
        rendered.fields.sortedBy { it.start }.forEach { field ->
            if (field.start >= previewIndex) {
                addPreviewText(panel, rendered.text.substring(previewIndex, field.start), ui)
            }
            if (field.name !in valueReaders) {
                when (field.inputType) {
                    TemplateFieldInputType.TEXT -> {
                        val input = ui.input(field.label, field.defaultValue).apply {
                            hint = ""
                        }
                        if (!field.multiline) {
                            input.setSingleLine(true)
                            input.maxLines = 1
                        }
                        valueReaders[field.name] = { input.text.toString() }
                        if (firstTextInput == null) firstTextInput = input
                        input.scrollIntoViewWhenFocused(formScroll)
                        panel.addView(ui.fieldGroup(field.label, input))
                    }
                    TemplateFieldInputType.CHOICE -> {
                        val spinner = ui.spinner(field.options)
                        val defaultIdx = field.optionValues.indexOfFirst { it == field.defaultValue }
                            .takeIf { it >= 0 }
                            ?: field.options.indexOfFirst { it == field.defaultValue }
                        if (defaultIdx >= 0) spinner.setSelection(defaultIdx, false)
                        valueReaders[field.name] = {
                            field.optionValues.getOrElse(spinner.selectedItemPosition) {
                                spinner.selectedItem?.toString().orEmpty()
                            }
                        }
                        panel.addView(ui.fieldGroup(field.label, spinner))
                    }
                    TemplateFieldInputType.DATE,
                    TemplateFieldInputType.TIME -> {
                        val button = dateTimeFieldButton(field.inputType, field.label, field.defaultValue, ui)
                        valueReaders[field.name] = { button.text.toString() }
                        panel.addView(ui.fieldGroup(field.label, button))
                    }
                }
            } else {
                addPreviewText(panel, "⟦${field.label}⟧", ui)
            }
            previewIndex = maxOf(previewIndex, field.end)
        }
        addPreviewText(panel, rendered.text.substring(previewIndex.coerceAtMost(rendered.text.length)), ui)
        val footer = overlayActionFooter(
            ui,
            onCancel = { hideFormOverlay() },
            onPrimary = {
                val values = valueReaders.mapValues { it.value.invoke() }
                val completed = rendered.fillFields(values)
                scheduleFormApply(node, 120L) {
                    applyExpansion(node, originalText, match, completed, packageName, settings)
                }
            },
        )
        val bounds = displayBounds(windowManager)
        val maxContentHeight = (bounds.height() * 0.5f).toInt().coerceAtLeast(dp(160))
        formScroll.setMaxHeight(maxContentHeight)
        val root = buildFormOverlayRoot(panel, footer, formScroll, ui.panel(), ui)
        val params = overlayDialogParams(windowManager, softInput = true)
        runCatching {
            windowManager.addView(root, params)
            formOverlay = root
            firstTextInput?.let { first ->
                first.requestFocus()
                first.setSelection(first.text.length)
                first.postDelayed({
                    (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(first, InputMethodManager.SHOW_IMPLICIT)
                }, 150L)
            }
        }.onFailure {
            pendingFormNode = null
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    private fun showChoiceOverlay(
        node: AccessibilityNodeInfo,
        originalText: String,
        match: ExpansionMatch,
        rendered: RenderedTemplate,
        packageName: String,
        settings: AppSettings,
        field: TemplateFieldRequest,
    ) {
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(8))
            addView(ui.title(getString(R.string.svc_choose_field, field.label)).apply {
                setPadding(0, 0, 0, dp(8))
            })
            val preview = rendered.text.substring(0, field.start) + "[…]" +
                rendered.text.substring(field.end.coerceAtMost(rendered.text.length))
            addView(ui.body(preview, secondary = true).apply {
                setPadding(0, 0, 0, dp(10))
            })
        }
        field.options.forEachIndexed { index, option ->
            panel.addView(ui.choiceOption(option) {
                val completed = rendered.fillFields(
                    mapOf(field.name to field.optionValues.getOrElse(index) { option }),
                )
                scheduleFormApply(node, 80L) {
                    applyExpansion(node, originalText, match, completed, packageName, settings)
                }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) })
        }
        val footer = overlayCancelFooter(ui) { hideFormOverlay() }
        val bounds = displayBounds(windowManager)
        val maxContentHeight = (bounds.height() * 0.55f).toInt().coerceAtLeast(dp(180))
        val root = buildPickerOverlayRoot(panel, footer, field.options.size, maxContentHeight, ui.panel(), ui)
        val params = overlayDialogParams(windowManager, softInput = false)
        runCatching {
            windowManager.addView(root, params)
            formOverlay = root
        }.onFailure {
            pendingFormNode = null
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    private fun overlayDialogParams(windowManager: WindowManager, softInput: Boolean): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            (displayBounds(windowManager).width() * 0.9f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.35f
            if (softInput) {
                @Suppress("DEPRECATION")
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        }

    private fun overlayCancelFooter(
        ui: OverlayViews,
        onCancel: () -> Unit,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        minimumHeight = dp(56)
        addView(
            ui.footerButton(getString(R.string.action_cancel), primary = false, onCancel),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(48),
            ),
        )
    }

    private fun overlayActionFooter(
        ui: OverlayViews,
        primaryLabel: String = getString(R.string.svc_insert),
        onCancel: () -> Unit,
        onPrimary: () -> Unit,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        minimumHeight = dp(56)
        addView(
            ui.footerButton(getString(R.string.action_cancel), primary = false, onCancel),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(48),
            ).apply { marginEnd = dp(8) },
        )
        addView(
            ui.footerButton(primaryLabel, primary = true, onPrimary),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(48),
            ),
        )
    }

    private fun buildOverlayRoot(
        content: LinearLayout,
        footer: LinearLayout,
        background: android.graphics.drawable.Drawable,
        ui: OverlayViews,
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        this.background = background
        addView(
            content,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        addView(
            ui.divider(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ui.dp(1),
            ).apply {
                topMargin = ui.dp(4)
                marginStart = ui.dp(16)
                marginEnd = ui.dp(16)
            },
        )
        addView(
            footer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    private fun buildPickerOverlayRoot(
        content: LinearLayout,
        footer: LinearLayout,
        itemCount: Int,
        maxContentHeightPx: Int,
        background: android.graphics.drawable.Drawable,
        ui: OverlayViews,
    ): LinearLayout = if (itemCount > 6) {
        buildScrollableOverlayRoot(content, footer, maxContentHeightPx, background, ui)
    } else {
        buildOverlayRoot(content, footer, background, ui)
    }

    private fun buildFormOverlayRoot(
        content: LinearLayout,
        footer: LinearLayout,
        scroll: BoundedScrollView,
        background: android.graphics.drawable.Drawable,
        ui: OverlayViews,
    ): LinearLayout {
        scroll.addView(content)
        attachKeyboardScrollAssist(scroll, content)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            this.background = background
            addView(
                scroll,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            addView(
                ui.divider(),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    ui.dp(1),
                ).apply {
                    topMargin = ui.dp(4)
                    marginStart = ui.dp(16)
                    marginEnd = ui.dp(16)
                },
            )
            addView(
                footer,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    private fun buildScrollableOverlayRoot(
        content: LinearLayout,
        footer: LinearLayout,
        maxContentHeightPx: Int,
        background: android.graphics.drawable.Drawable,
        ui: OverlayViews,
        fixedHeight: Boolean = false,
    ): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            this.background = background
        }
        val scroll = BoundedScrollView(this, maxContentHeightPx, exactHeight = fixedHeight).apply { addView(content) }
        attachKeyboardScrollAssist(scroll, content)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            ui.divider(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ui.dp(1),
            ).apply {
                topMargin = ui.dp(4)
                marginStart = ui.dp(16)
                marginEnd = ui.dp(16)
            },
        )
        root.addView(
            footer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        return root
    }

    private fun attachKeyboardScrollAssist(scroll: BoundedScrollView, content: LinearLayout) {
        val baseBottomPadding = content.paddingBottom
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            val visible = Rect()
            scroll.getWindowVisibleDisplayFrame(visible)
            val screenHeight = scroll.rootView.height
            val keyboardHeight = (screenHeight - visible.bottom).coerceAtLeast(0)
            val extra = if (keyboardHeight > screenHeight * 0.12) keyboardHeight else 0
            val targetBottom = baseBottomPadding + extra
            if (content.paddingBottom != targetBottom) {
                content.setPadding(
                    content.paddingLeft,
                    content.paddingTop,
                    content.paddingRight,
                    targetBottom,
                )
            }
        }
        scroll.viewTreeObserver.addOnGlobalLayoutListener(listener)
        scroll.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                scroll.viewTreeObserver.removeOnGlobalLayoutListener(listener)
            }
        })
    }

    private fun EditText.scrollIntoViewWhenFocused(scroll: ScrollView) {
        setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) return@setOnFocusChangeListener
            postDelayed({
                val rect = Rect(0, 0, width, height)
                requestRectangleOnScreen(rect, false)
                scroll.post { scroll.smoothScrollTo(0, bottom) }
            }, 180L)
        }
    }

    private fun addPreviewText(panel: LinearLayout, value: String, ui: OverlayViews) {
        if (value.isEmpty()) return
        panel.addView(ui.body(value, 14f, secondary = true).apply {
            setTextIsSelectable(false)
            setPadding(0, dp(2), 0, dp(6))
        })
    }

    private fun dateTimeFieldButton(
        inputType: TemplateFieldInputType,
        label: String,
        defaultValue: String,
        ui: OverlayViews,
    ): TextView = ui.pickerField(
        defaultValue.ifBlank {
            SimpleDateFormat(
                if (inputType == TemplateFieldInputType.DATE) "yyyy-MM-dd" else "HH:mm",
                Locale.getDefault(),
            ).format(Calendar.getInstance().time)
        },
    ).apply {
        val calendar = Calendar.getInstance()
        contentDescription = label
        setOnClickListener {
            val dialogContext = ContextThemeWrapper(
                this@ExpansionAccessibilityService,
                if (ui.theme.dark) R.style.Theme_Expanda_Dialog_Dark else R.style.Theme_Expanda_Dialog_Light,
            )
            val dialog = if (inputType == TemplateFieldInputType.DATE) {
                DatePickerDialog(
                    dialogContext,
                    { _, year, month, day -> text = "%04d-%02d-%02d".format(year, month + 1, day) },
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH),
                )
            } else {
                TimePickerDialog(
                    dialogContext,
                    { _, hour, minute -> text = "%02d:%02d".format(hour, minute) },
                    calendar.get(Calendar.HOUR_OF_DAY),
                    calendar.get(Calendar.MINUTE),
                    true,
                )
            }
            activeFieldDialog?.dismiss()
            activeFieldDialog = dialog
            dialog.setOnDismissListener { if (activeFieldDialog === dialog) activeFieldDialog = null }
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
            dialog.show()
        }
    }

    private fun scheduleFormApply(
        node: AccessibilityNodeInfo,
        delayMillis: Long,
        apply: () -> Unit,
    ) {
        formOverlay?.let { runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } }
        formOverlay = null
        pendingFormApply?.let(mainHandler::removeCallbacks)
        val task = Runnable {
            if (pendingFormNode !== node) return@Runnable
            pendingFormApply = null
            pendingFormNode = null
            try {
                apply()
            } finally {
                @Suppress("DEPRECATION")
                node.recycle()
            }
        }
        pendingFormApply = task
        mainHandler.postDelayed(task, delayMillis)
    }

    private fun hideFormOverlay() {
        overlayKeyboardWatcher = null
        pendingFormApply?.let(mainHandler::removeCallbacks)
        pendingFormApply = null
        activeFieldDialog?.dismiss()
        activeFieldDialog = null
        val overlay = formOverlay
        formOverlay = null
        if (overlay != null) runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(overlay) }
        pendingFormNode?.let {
            @Suppress("DEPRECATION")
            it.recycle()
        }
        pendingFormNode = null
        restorePaletteKeyboard()
    }

    private fun vibrate() {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        vibrator.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun setSelection(node: AccessibilityNodeInfo, start: Int, end: Int): Boolean = runCatching {
        node.performAction(
            AccessibilityNodeInfo.ACTION_SET_SELECTION,
            Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
            },
        )
    }.getOrDefault(false)

    /**
     * Positions the caret / selection after an [AccessibilityNodeInfo.ACTION_SET_TEXT] call.
     *
     * WebView-based editors (Gmail composer, Chrome, Obsidian) apply the text change
     * asynchronously in Blink. The immediate ACTION_SET_SELECTION lands before the
     * DOM catches up and Chromium collapses the caret to position 0. We clear our
     * per-service cache, refresh the node so future reads see fresh data, apply the
     * selection once, and schedule a second attempt on the next frame that only
     * fires if the caret really did drift from what we requested.
     */
    private fun commitSelectionAfterSetText(
        node: AccessibilityNodeInfo,
        start: Int,
        end: Int = start,
    ) {
        clearAccessibilityCache()
        runCatching { node.refresh() }
        setSelection(node, start, end)

        val packageName = node.packageName?.toString().orEmpty()
        if (packageName.isEmpty()) return
        val anchor = createSuggestionAnchor(node, packageName)
        mainHandler.postDelayed(
            {
                val fresh = findAnchoredEditor(anchor) ?: return@postDelayed
                try {
                    val actualEnd = fresh.textSelectionEnd
                    val actualStart = fresh.textSelectionStart
                    if (actualEnd != end || actualStart != start) {
                        runCatching { fresh.refresh() }
                        setSelection(fresh, start, end)
                    }
                } finally {
                    @Suppress("DEPRECATION")
                    fresh.recycle()
                }
            },
            WEBVIEW_SELECTION_RETRY_DELAY_MS,
        )
    }

    /** Drops the framework's per-service node cache; a no-op below API 33. */
    private fun clearAccessibilityCache() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { clearCache() }
        }
    }

    /**
     * True when [node] is a native Android EditText / AutoCompleteTextView (or any
     * subclass). ACTION_SET_TEXT is only reliable for these; anything else — WebView
     * editors (Chrome, Discord message input), Compose text fields exposed with a
     * generic class name, custom OEM widgets, canvas-based editors — is routed
     * through ACTION_PASTE.
     *
     * An explicit package override lets us force paste for apps that lie about the
     * class name; today that list is empty because the offenders we've seen so far
     * (Obsidian) desync with paste too, so forcing it makes things worse.
     */
    private fun isNativeEditText(node: AccessibilityNodeInfo): Boolean {
        val className = node.className?.toString()
        val packageName = node.packageName?.toString()
        if (WebViewEditorDetection.requiresPasteWrite(packageName)) return false
        return WebViewEditorDetection.isNativeEditorClass(className)
    }

    /** Apply an action as one atomic field update, with the existing fallback for editors that reject ACTION_SET_TEXT. */
    /**
     * Writes an action's result and arms Backspace undo. An action that runs a script first
     * removes its shortcut, shows a spinner at the caret and finishes when the script returns.
     */
    private fun deliverAction(
        node: AccessibilityNodeInfo,
        anchor: SuggestionAnchor,
        originalText: String,
        originalCursor: Int,
        outcome: ActionOutcome,
        settings: AppSettings,
    ) {
        if (!applyAction(node, originalText, outcome, settings)) return
        lastAppliedText = outcome.text
        lastAppliedAt = SystemClock.elapsedRealtime()
        val deferred = outcome.deferred
        if (deferred == null) {
            reversibleExpansion = if (settings.undoExpansionOnBackspace) {
                ExpansionUndoPolicy.forAction(
                    anchor, originalText, originalCursor, outcome, outcome.definition.shortcut,
                )
            } else {
                null
            }
            handleActionRequest(outcome.request, outcome.text)
            return
        }
        reversibleExpansion = null
        showActionSpinner(node, deferred.baseCursor, settings)
        val shortcut = outcome.definition.shortcut
        val locale = java.util.Locale.getDefault().toLanguageTag()
        val job = scope.launch {
            val runner = app.scriptRunner
            val segment = deferred.baseText.substring(deferred.range.first, deferred.range.last + 1)
            val caretInSegment = (deferred.baseCursor - deferred.range.first).coerceIn(0, segment.length)
            val result = deferred.plan.run(segment, runner, locale)
            // Where the caret goes: after the transformed text that preceded it.
            val resultCursor = when {
                result !is TransformResult.Done -> 0
                caretInSegment == segment.length -> result.text.length
                else -> (deferred.plan.run(segment.substring(0, caretInSegment), runner, locale) as? TransformResult.Done)
                    ?.text?.length?.coerceAtMost(result.text.length) ?: result.text.length
            }
            finishDeferredAction(anchor, deferred, shortcut, result, resultCursor)
        }
        job.invokeOnCompletion { mainHandler.post { if (pendingScriptJobs.remove(job) && pendingScriptJobs.isEmpty()) hideActionSpinner() } }
        pendingScriptJobs += job
    }

    private val pendingScriptJobs = mutableSetOf<kotlinx.coroutines.Job>()

    private fun finishDeferredAction(
        anchor: SuggestionAnchor,
        deferred: dev.diego.expanda.engine.DeferredTransform,
        shortcut: String,
        result: TransformResult,
        resultCursor: Int,
    ) {
        if (result !is TransformResult.Done) {
            val error = (result as TransformResult.Failed).error
            when (error?.kind) {
                dev.diego.expanda.engine.ScriptException.Kind.TIMEOUT -> showNotice(R.string.act_script_timeout)
                dev.diego.expanda.engine.ScriptException.Kind.UNAVAILABLE -> showNotice(R.string.act_script_unavailable)
                else -> showNotice(R.string.act_script_failed, error?.message.orEmpty())
            }
            return
        }
        clearAccessibilityCache()
        val node = findAnchoredEditor(anchor) ?: return showNotice(R.string.act_script_field_gone)
        try {
            if (!node.isEditable || coordinator.isPasswordField(node.inputType, node.isPassword)) return
            runCatching { node.refresh() }
            val current = node.text?.toString().orEmpty()
            val merged = DeferredActionMerge.merge(
                base = deferred.baseText,
                baseCursor = deferred.baseCursor,
                range = deferred.range,
                result = result.text,
                resultCursor = resultCursor,
                current = current,
            ) ?: return showNotice(R.string.act_script_text_changed)
            if (merged.text == current) return
            val settings = settingsRepository.settings.value
            if (!setFieldText(node, current, merged.text, merged.cursor, merged.cursor, settings)) return
            lastAppliedText = merged.text
            lastAppliedAt = SystemClock.elapsedRealtime()
            // Backspace right away brings back the shortcut and whatever was typed meanwhile.
            reversibleExpansion = if (!settings.undoExpansionOnBackspace) null else merged.typedAtCaret?.let { typed ->
                ReversibleExpansion(
                    anchor = anchor,
                    appliedText = merged.text,
                    appliedCursor = merged.cursor,
                    restoredText = current.replaceRange(deferred.baseCursor, deferred.baseCursor, shortcut),
                    restoredCursor = deferred.baseCursor + shortcut.length + typed.length,
                    matchId = ExpansionUndoPolicy.ACTION_MATCH_ID,
                    matchedText = shortcut,
                )
            }
        } finally {
            node.recycle()
        }
    }

    private var actionSpinner: View? = null
    private val overlayWindowManager get() = getSystemService(WINDOW_SERVICE) as WindowManager

    /** A small spinner right after the caret while a script action runs. */
    private fun showActionSpinner(node: AccessibilityNodeInfo, caret: Int, settings: AppSettings) {
        hideActionSpinner()
        val size = dp(18)
        val pad = dp(5)
        val box = size + pad * 2
        val field = Rect().also(node::getBoundsInScreen)
        val caretRect = caretBounds(node, caret)
        val x = (caretRect?.right ?: (field.right - box - dp(8))) + dp(2)
        val centerY = caretRect?.centerY() ?: field.centerY()
        val ui = dev.diego.expanda.service.overlay.OverlayViews(this, resolveNativeTheme(this, settings))
        val spinner = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
            isIndeterminate = true
            indeterminateTintList = android.content.res.ColorStateList.valueOf(resolveNativeTheme(this@ExpansionAccessibilityService, settings).primary)
            contentDescription = getString(R.string.act_script_running)
        }
        val container = FrameLayout(this).apply {
            setPadding(pad, pad, pad, pad)
            background = ui.panel(box / 2)
            elevation = dp(4).toFloat()
            addView(spinner, FrameLayout.LayoutParams(size, size))
        }
        val params = WindowManager.LayoutParams(
            box,
            box,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x.coerceIn(0, (resources.displayMetrics.widthPixels - box).coerceAtLeast(0))
            this.y = (centerY - box / 2).coerceAtLeast(0)
        }
        runCatching {
            overlayWindowManager.addView(container, params)
            actionSpinner = container
        }
    }

    private fun hideActionSpinner() {
        actionSpinner?.let { view -> runCatching { overlayWindowManager.removeView(view) } }
        actionSpinner = null
    }

    /** Screen bounds of the character before [caret], from editors that report them. */
    private fun caretBounds(node: AccessibilityNodeInfo, caret: Int): Rect? = runCatching {
        val key = AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
        if (key !in node.availableExtraData) return null
        val index = (caret - 1).coerceAtLeast(0)
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, index)
            putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, 1)
        }
        if (!node.refreshWithExtraData(key, args)) return null
        @Suppress("DEPRECATION")
        val box = node.extras.getParcelableArray(key)?.firstOrNull() as? android.graphics.RectF ?: return null
        Rect().also { rect ->
            box.roundOut(rect)
            if (caret == 0) rect.right = rect.left
        }
    }.getOrNull()

    private fun applyAction(
        node: AccessibilityNodeInfo,
        originalText: String,
        outcome: ActionOutcome,
        settings: AppSettings,
    ): Boolean {
        return setFieldText(
            node = node,
            originalText = originalText,
            newText = outcome.text,
            selectionStart = outcome.selectionStart,
            selectionEnd = outcome.selectionEnd,
            settings = settings,
        )
    }

    private fun setFieldText(
        node: AccessibilityNodeInfo,
        originalText: String,
        newText: String,
        selectionStart: Int,
        selectionEnd: Int,
        settings: AppSettings,
    ): Boolean {
        // Same rationale as applyExpansion: only trust ACTION_SET_TEXT on native EditText.
        val nativeEditor = isNativeEditText(node)
        if (nativeEditor && writeViaSetText(node, newText, selectionStart, selectionEnd)) {
            return true
        }
        val pasted = settings.pasteFallbackEnabled && pasteReplacement(
            node = node,
            start = 0,
            end = originalText.length,
            replacement = newText,
            cursor = selectionStart,
        ) && setSelection(node, selectionStart, selectionEnd)
        if (pasted) return true
        // Last-resort fallback for exotic non-native editors that refuse ACTION_PASTE.
        return !nativeEditor && writeViaSetText(node, newText, selectionStart, selectionEnd)
    }

    /**
     * Sends the whole field text through [AccessibilityNodeInfo.ACTION_SET_TEXT] and
     * commits the resulting selection with the WebView-aware retry helper.
     * Returns false if the editor rejected the action.
     */
    private fun writeViaSetText(
        node: AccessibilityNodeInfo,
        finalText: String,
        selectionStart: Int,
        selectionEnd: Int,
    ): Boolean {
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return false
        commitSelectionAfterSetText(node, selectionStart, selectionEnd)
        return true
    }

    private fun clearExpansionUndo() {
        reversibleExpansion = null
        suppressedExpansion = null
    }

    private fun handleActionRequest(request: ActionRequest?, text: String) {
        when (request) {
            null -> Unit
            is ActionRequest.Copy -> writeClipboard(request.text)
            is ActionRequest.Share -> shareText(request.text)
            ActionRequest.ToggleSuggestions -> {
                val enabled = !settingsRepository.settings.value.suggestionEnabled
                hideSuggestions()
                scope.launch { settingsRepository.setSuggestionEnabled(enabled) }
            }
            ActionRequest.OpenNewSnippet -> openNewSnippetEditor()
            ActionRequest.OpenClipboardPicker -> {
                val root = rootInActiveWindow ?: return
                val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                try {
                    if (focused != null && focused.isEditable && !coordinator.isPasswordField(focused.inputType, focused.isPassword)) {
                        val pkg = focused.packageName?.toString().orEmpty()
                        val fieldText = editableText(focused)
                        val cur = focused.textSelectionEnd.takeIf { it in 0..fieldText.length } ?: fieldText.length
                        showClipboardPickerOverlay(
                            AccessibilityNodeInfo.obtain(focused),
                            fieldText,
                            cur,
                            pkg,
                            settingsRepository.settings.value,
                        )
                    }
                } finally {
                    focused.safeRecycle()
                    root.safeRecycle()
                }
            }
            ActionRequest.OpenCommandPalette -> {
                val root = rootInActiveWindow ?: return
                val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                try {
                    if (focused != null && focused.isEditable) {
                        val pkg = focused.packageName?.toString().orEmpty()
                        val fieldText = editableText(focused)
                        val cur = focused.textSelectionEnd.takeIf { it in 0..fieldText.length } ?: fieldText.length
                        showCommandPaletteOverlay(
                            AccessibilityNodeInfo.obtain(focused),
                            fieldText,
                            cur,
                            cur,
                            pkg,
                            settingsRepository.settings.value,
                        )
                    }
                } finally {
                    focused.safeRecycle()
                    root.safeRecycle()
                }
            }
            ActionRequest.OpenQuickCapture -> {
                showQuickNoteOverlay(settingsRepository.settings.value)
            }
        }
    }

    private fun writeClipboard(text: String) {
        clipboardMonitor.markSelfWrite(text)
        val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("Expanda action", text))
    }

    private fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            startActivity(
                Intent.createChooser(send, getString(R.string.svc_share_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun openNewSnippetEditor() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    putExtra(EXTRA_OPEN_NEW_SNIPPET, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
            )
        }
    }

    private fun writeViaAccessibilityIme(
        originalText: String,
        replaceFrom: Int,
        replaceTo: Int,
        replacement: String,
        finalCursor: Int,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val ime = accessibilityIme ?: return false
        if (!ime.currentInputStarted) return false
        val ic = ime.currentInputConnection ?: return false
        if (replaceTo != originalText.length) return false

        val expectedTarget = originalText.substring(replaceFrom, replaceTo)
        val surrounding = runCatching {
            ic.getSurroundingText(expectedTarget.length, 0, 0)?.text?.toString()
        }.getOrNull()
        if (surrounding != expectedTarget) return false

        val deleteCount = replaceTo - replaceFrom
        return runCatching {
            if (deleteCount > 0) {
                ic.deleteSurroundingText(deleteCount, 0)
            }
            val expectedEndCursor = replaceFrom + replacement.length
            if (finalCursor == expectedEndCursor) {
                ic.commitText(replacement, 1, null)
            } else {
                val rel = (finalCursor - replaceFrom).coerceIn(0, replacement.length)
                val beforeCursor = replacement.substring(0, rel)
                val afterCursor = replacement.substring(rel)
                if (beforeCursor.isNotEmpty()) ic.commitText(beforeCursor, 1, null)
                if (afterCursor.isNotEmpty()) {
                    ic.commitText(afterCursor, 1, null)
                    ic.setSelection(replaceFrom + rel, replaceFrom + rel)
                }
            }
            true
        }.getOrDefault(false)
    }

    private fun pasteReplacement(
        node: AccessibilityNodeInfo,
        start: Int,
        end: Int,
        replacement: String,
        cursor: Int,
    ): Boolean {
        val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        return withTemporaryClipboard(manager, replacement, clipboardMonitor, { restore ->
            mainHandler.postDelayed({ restore() }, CLIPBOARD_RESTORE_DELAY_MS)
        }) {
            if (!setSelection(node, start, end)) return@withTemporaryClipboard false
            val pasted = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)
            if (pasted) setSelection(node, cursor, cursor)
            pasted
        }
    }

    private fun showClipboardPickerOverlay(
        node: AccessibilityNodeInfo,
        originalText: String,
        cursor: Int,
        packageName: String,
        settings: AppSettings,
    ) {
        hideFormOverlay()
        pendingFormNode = node
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        val entries = clipboardRepository.entries.value.take(20)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(8))
            addView(ui.title(getString(R.string.svc_clipboard_title)).apply { setPadding(dp(6), dp(2), dp(6), dp(8)) })
            if (entries.isEmpty()) {
                addView(ui.body(getString(R.string.svc_clipboard_empty), secondary = true).apply {
                    setPadding(dp(8), dp(12), dp(8), dp(12))
                })
            }
            entries.forEach { entry ->
                val label = (if (entry.pinned) "★ " else "") + entry.text.replace('\n', ' ').take(160)
                addView(ui.choiceOption(label) {
                    scheduleFormApply(node, 80L) {
                        val updated = originalText.replaceRange(cursor, cursor, entry.text)
                        val nextCursor = cursor + entry.text.length
                        if (setFieldText(node, originalText, updated, nextCursor, nextCursor, settings)) {
                            lastAppliedText = updated
                            lastAppliedAt = SystemClock.elapsedRealtime()
                        }
                    }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                })
            }
        }
        val footer = overlayCancelFooter(ui) { hideFormOverlay() }
        val bounds = displayBounds(windowManager)
        val maxContentHeight = (bounds.height() * 0.55f).toInt().coerceAtLeast(dp(180))
        val root = buildPickerOverlayRoot(content, footer, entries.size, maxContentHeight, ui.panel(22), ui)
        val params = overlayDialogParams(windowManager, softInput = false)
        runCatching {
            windowManager.addView(root, params)
            formOverlay = root
        }.onFailure {
            pendingFormNode = null
            node.safeRecycle()
        }
    }

    private fun showCommandPaletteOverlay(
        node: AccessibilityNodeInfo,
        originalText: String,
        replaceFrom: Int,
        replaceTo: Int,
        packageName: String,
        settings: AppSettings,
        titleText: String = getString(R.string.svc_search_commands_title),
    ) {
        hideFormOverlay()
        pendingFormNode = node
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        val searchBox = ui.input(getString(R.string.svc_filter_hint), "").apply { setSingleLine(true) }
        val listLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pkg = packageName.takeIf(String::isNotEmpty)
        val portableMatches = repository.matches.value.filter {
            it.enabled && it.runsOnAndroid && it.appliesToPackage(pkg)
        }
        val commands = if (pluginRegistry.isEnabled(dev.diego.expanda.plugin.BuiltInPlugins.COMMAND_PALETTE)) {
            pluginRegistry.allCommands()
        } else emptyList()

        fun populate(query: String) {
            listLayout.removeAllViews()
            val q = query.trim()
            // The typed text can be saved as a note: the main destination first, the others at the end.
            fun addSaveNote(target: CaptureTargetConfig) {
                listLayout.addView(ui.choiceOption(getString(R.string.svc_save_note_in, target.name, q.take(60))) {
                    afterRemovingTrigger(node, originalText, replaceFrom, replaceTo, settings) { saveNote(q, target, settings) }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                })
            }
            val notesInPalette = if (pluginRegistry.noteMenus.value.palette) noteTargets() else emptyList()
            val noteTargets = if (q.isNotBlank()) notesInPalette else emptyList()
            noteTargets.firstOrNull()?.let(::addSaveNote)
            portableMatches.filter {
                q.isBlank() ||
                    it.trigger.contains(q, true) ||
                    it.label.contains(q, true) ||
                    it.replace.contains(q, true)
            }.take(20).forEach { match ->
                val title = "${match.trigger} — ${match.label.ifBlank { match.replace.replace('\n', ' ').take(80) }}"
                fun use(match: TextMatch) {
                    val expMatch = ExpansionMatch(
                        match = match,
                        replaceFrom = replaceFrom,
                        replaceTo = replaceTo,
                        matchedText = originalText.substring(replaceFrom, replaceTo),
                    )
                    val rendered = renderMatch(expMatch)
                    formOverlay?.let { overlay -> runCatching { windowManager.removeView(overlay) } }
                    formOverlay = null
                    pendingFormNode = null
                    restorePaletteKeyboard()
                    if (rendered.requiresInput) {
                        showFormOverlay(node, originalText, expMatch, rendered, packageName, settings)
                    } else {
                        try {
                            applyExpansion(node, originalText, expMatch, rendered, packageName, settings)
                        } finally {
                            node.safeRecycle()
                        }
                    }
                }
                val option = ui.choiceOption(title) { use(match) }
                val mainNote = notesInPalette.firstOrNull()
                val row = if (mainNote == null) option else LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(option, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    // Any snippet can go to a note from here, even if it normally writes its text.
                    addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_qs_note)
                        setColorFilter(ui.theme.primary)
                        contentDescription = getString(R.string.svc_save_note_in, mainNote.name, match.trigger)
                        setPadding(dp(12), dp(12), dp(12), dp(12))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { use(match.copy(captureTargetId = mainNote.id, captureOnly = true)) }
                    }, LinearLayout.LayoutParams(dp(48), dp(48)))
                }
                listLayout.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                })
            }
            commands.filter {
                q.isBlank() || it.title.contains(q, true) || it.subtitle.contains(q, true)
            }.take(10).forEach { cmd ->
                val isNote = cmd.pluginId == BuiltInPlugins.QUICK_CAPTURE
                val label = if (isNote) cmd.title else "⌘ ${cmd.title}"
                listLayout.addView(ui.choiceOption(label) {
                    if (isNote) {
                        afterRemovingTrigger(node, originalText, replaceFrom, replaceTo, settings) {
                            showQuickNoteOverlay(settings, targetId = cmd.payload)
                        }
                    } else {
                        restorePaletteKeyboard()
                        scheduleFormApply(node, 80L) {
                            val resultText = pluginRegistry.runCommand(cmd).getOrDefault(cmd.payload)
                            val updated = originalText.replaceRange(replaceFrom, replaceTo, resultText)
                            val nextCursor = replaceFrom + resultText.length
                            setFieldText(node, originalText, updated, nextCursor, nextCursor, settings)
                        }
                    }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                })
            }
            noteTargets.drop(1).forEach(::addSaveNote)
        }
        populate("")
        searchBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) { populate(s?.toString().orEmpty()) }
        })
        // The palette window takes focus, so the app's keyboard closes. The filter field gets the
        // focus right away and reopens the keyboard for itself.
        searchBox.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                searchBox.postDelayed({
                    runCatching {
                        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                            .showSoftInput(searchBox, InputMethodManager.SHOW_IMPLICIT)
                    }
                }, 120L)
            }
        }

        val footer = overlayCancelFooter(ui) { hideFormOverlay() }
        val bounds = displayBounds(windowManager)
        val maxContentHeight = (bounds.height() * 0.55f).toInt().coerceAtLeast(dp(200))
        val root = buildPalettePanel(ui, titleText, searchBox, listLayout, footer, maxContentHeight, fixedHeight = false)
        val closeOnBack = View.OnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) hideFormOverlay()
                true
            } else {
                false
            }
        }
        root.setOnKeyListener(closeOnBack)
        searchBox.setOnKeyListener(closeOnBack)
        // Tapping outside the panel closes it, like a cancelable dialog.
        val params = overlayDialogParams(windowManager, softInput = true).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
            @Suppress("DEPRECATION")
            // We place the panel ourselves; letting the system resize it as well clips the footer.
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
        }
        root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                hideFormOverlay()
                true
            } else {
                false
            }
        }
        restorePaletteKeyboard()
        runCatching {
            windowManager.addView(root, params)
            formOverlay = root
            keepAboveKeyboard(root, params, windowManager, maxContentHeight)
            searchBox.requestFocus()
        }.onFailure {
            restorePaletteKeyboard()
            pendingFormNode = null
            node.safeRecycle()
        }
    }

    /**
     * Shared panel for the command palette and the live palette: title, optional filter field,
     * a bounded list and a footer. [fixedHeight] keeps the list at its maximum height so the
     * panel never resizes while its rows change.
     */
    private fun buildPalettePanel(
        ui: OverlayViews,
        titleText: String,
        searchBox: View?,
        list: View,
        footer: LinearLayout,
        maxContentHeight: Int,
        fixedHeight: Boolean,
    ): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(8))
            addView(ui.title(titleText).apply { setPadding(0, 0, 0, dp(8)) })
            if (searchBox != null) {
                addView(searchBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(10)
                })
            }
            addView(list)
        }
        return buildScrollableOverlayRoot(header, footer, maxContentHeight, ui.panel(22), ui, fixedHeight)
    }

    private fun restorePaletteKeyboard() {
        runCatching { softKeyboardController.setShowMode(AccessibilityService.SHOW_MODE_AUTO) }
    }

    /**
     * Docks an overlay panel just above the keyboard while it is open, so the footer (Cancel)
     * stays reachable, and centers it again when the keyboard closes. The keyboard is measured
     * from its own window on screen: the panel's insets stop reporting it once the panel sits
     * above it, which would bounce the panel back down.
     */
    private fun keepAboveKeyboard(
        root: LinearLayout,
        params: WindowManager.LayoutParams,
        windowManager: WindowManager,
        maxContentHeight: Int,
    ) {
        val scroll = root.getChildAt(0) as? BoundedScrollView
        val margin = dp(12)
        var lastKeyboard = -1
        fun keyboardHeight(): Int {
            val screen = displayBounds(windowManager)
            val imeWindow = runCatching {
                windows.firstOrNull { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            }.getOrNull()
            if (imeWindow != null) {
                val bounds = Rect()
                imeWindow.getBoundsInScreen(bounds)
                return (screen.bottom - bounds.top).coerceIn(0, screen.height())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val insets = root.rootWindowInsets ?: return 0
                if (!insets.isVisible(android.view.WindowInsets.Type.ime())) return 0
                val bottom = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
                return if (bottom > 0) bottom else lastKeyboard.coerceAtLeast(0)
            }
            return 0
        }
        fun update() {
            if (formOverlay !== root || !root.isAttachedToWindow) return
            val keyboard = keyboardHeight()
            if (keyboard == lastKeyboard) return
            lastKeyboard = keyboard
            val screen = displayBounds(windowManager).height()
            if (keyboard > 0) {
                params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                params.y = keyboard + margin
                // Everything but the list (title, filter, divider, Cancel) keeps its height.
                val chrome = if (root.height > 0 && scroll != null) root.height - scroll.height else dp(200)
                val available = screen - keyboard - margin - dp(40) - chrome
                scroll?.setMaxHeight(available.coerceIn(dp(72), maxContentHeight))
            } else {
                params.gravity = Gravity.CENTER
                params.y = 0
                scroll?.setMaxHeight(maxContentHeight)
            }
            runCatching { windowManager.updateViewLayout(root, params) }
        }
        overlayKeyboardWatcher = { root.post { update() } }
        root.setOnApplyWindowInsetsListener { view, insets ->
            view.post { update() }
            insets
        }
        // The keyboard animates in; check again once it has settled.
        listOf(150L, 400L, 800L).forEach { delay -> root.postDelayed({ update() }, delay) }
    }

    // ── Quick notes ─────────────────────────────────────────────────────

    private fun noteTargets(): List<CaptureTargetConfig> =
        if (pluginRegistry.isEnabled(BuiltInPlugins.QUICK_CAPTURE)) pluginRegistry.captureTargets.value else emptyList()

    /** Destination of a snippet that saves notes. If it was deleted, the main one takes its place. */
    private fun noteTargetOf(match: TextMatch): CaptureTargetConfig? {
        val id = match.captureTargetId?.takeIf(String::isNotBlank) ?: return null
        val targets = noteTargets()
        return targets.firstOrNull { it.id == id } ?: targets.firstOrNull()
    }

    /** Closes the palette, deletes the trigger from the field and then runs [action]. */
    private fun afterRemovingTrigger(
        node: AccessibilityNodeInfo,
        originalText: String,
        replaceFrom: Int,
        replaceTo: Int,
        settings: AppSettings,
        action: () -> Unit,
    ) {
        restorePaletteKeyboard()
        scheduleFormApply(node, 80L) {
            val clean = originalText.removeRange(replaceFrom, replaceTo)
            if (setFieldText(node, originalText, clean, replaceFrom, replaceFrom, settings)) {
                lastAppliedText = clean
                lastAppliedAt = SystemClock.elapsedRealtime()
            }
            action()
        }
    }

    private fun saveNote(text: String, target: CaptureTargetConfig, settings: AppSettings) {
        // The app's scope: the note must be written even if the service stops right now.
        app.applicationScope.launch(Dispatchers.IO) {
            val result = pluginRegistry.quickCapture.appendNote(text, target)
            mainHandler.post {
                result.onSuccess { showNoteBar(it.note, settings) }
                    .onFailure { showNotice(R.string.svc_note_failed) }
            }
        }
    }

    private fun hideNoteBar() {
        mainHandler.removeCallbacks(noteBarTimeout)
        noteBar?.let { view -> runCatching { overlayWindowManager.removeView(view) } }
        noteBar = null
    }

    /** Short confirmation at the top of the screen. It never takes the focus from the app being used. */
    private fun showNoteBar(note: SavedNote, settings: AppSettings) {
        hideNoteBar()
        if (activeService?.get() !== this) return
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        fun action(label: Int, onClick: () -> Unit) = ui.body(getString(label)).apply {
            setTextColor(ui.theme.primary)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(12), 0, dp(12), 0)
            isClickable = true
            setOnClickListener {
                hideNoteBar()
                onClick()
            }
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(4), 0)
            background = ui.panel(16)
            elevation = dp(6).toFloat()
            addView(
                ui.body(getString(R.string.svc_saved_to, note.targetName)).apply {
                    maxLines = 2
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(action(R.string.ui_undo) {
                app.applicationScope.launch(Dispatchers.IO) {
                    pluginRegistry.quickCapture.undo(note)
                        .onSuccess { showNotice(R.string.svc_note_undone) }
                        .onFailure { showNotice(R.string.svc_note_undo_failed) }
                }
            })
            addView(action(R.string.svc_note_open) { openNote(note) })
        }
        val params = WindowManager.LayoutParams(
            (displayBounds(overlayWindowManager).width() * 0.92f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = safeTop()
        }
        runCatching {
            overlayWindowManager.addView(bar, params)
            noteBar = bar
            mainHandler.postDelayed(noteBarTimeout, NOTE_BAR_MS)
        }
    }

    private fun openNote(note: SavedNote) {
        scope.launch {
            val opened = withContext(Dispatchers.IO) { pluginRegistry.quickCapture.open(note) }
            if (!opened) showNotice(R.string.svc_note_no_app)
        }
    }

    private fun showQuickNoteOverlay(settings: AppSettings, targetId: String? = null) {
        val targets = noteTargets().ifEmpty { return }
        hideFormOverlay()
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        val spinner = ui.spinner(targets.map { it.name })
        spinner.setSelection(targets.indexOfFirst { it.id == targetId }.coerceAtLeast(0))
        val noteInput = ui.input(getString(R.string.svc_note_hint), "")
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(10))
            addView(ui.title(getString(R.string.plg_quick_capture_name)).apply { setPadding(0, 0, 0, dp(8)) })
            addView(ui.fieldGroup(getString(R.string.svc_content), noteInput))
            if (targets.size > 1) addView(ui.fieldGroup(getString(R.string.svc_target_note), spinner))
        }
        val footer = overlayActionFooter(
            ui = ui,
            primaryLabel = getString(R.string.svc_save_note),
            onCancel = { hideFormOverlay() },
            onPrimary = {
                val text = noteInput.text.toString()
                if (text.isNotBlank()) {
                    val target = targets.getOrElse(spinner.selectedItemPosition) { targets.first() }
                    hideFormOverlay()
                    saveNote(text, target, settings)
                }
            },
        )
        val bounds = displayBounds(windowManager)
        val root = buildScrollableOverlayRoot(content, footer, (bounds.height() * 0.5f).toInt().coerceAtLeast(dp(180)), ui.panel(22), ui)
        runCatching {
            windowManager.addView(root, overlayDialogParams(windowManager, softInput = true))
            formOverlay = root
            noteInput.requestFocus()
            noteInput.postDelayed({
                runCatching {
                    (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                        .showSoftInput(noteInput, InputMethodManager.SHOW_IMPLICIT)
                }
            }, 120L)
        }
    }

    private fun showSuggestions(
        anchorNode: AccessibilityNodeInfo,
        text: String,
        cursor: Int,
        packageName: String,
        settings: AppSettings,
        showAll: Boolean = false,
    ) {
        val typed = if (showAll) "" else currentToken(text, cursor)
        val minimumCharacters = settings.suggestionMinChars.coerceIn(1, MAX_SUGGESTION_LENGTH)
        if (!showAll && !SuggestionMatcher.canShow(typed, minimumCharacters)) {
            hideSuggestions()
            return
        }
        val pkg = packageName.takeIf(String::isNotEmpty)
        val suggestions = buildList<PopupSuggestion> {
            repository.matches.value.asSequence()
                .filter { it.enabled && it.runsOnAndroid && it.appliesToPackage(pkg) }
                .flatMap { match -> match.textTriggers().asSequence().map { match to it } }
                .filter { (_, trigger) ->
                    showAll || SuggestionMatcher.matchRange(trigger, typed, settings.matchFromBeginning) != null
                }
                .mapTo(this) { (match, trigger) -> PopupSuggestion.TextSnippet(match, trigger, typed) }
            if (settings.suggestionShowActions && !showAll) {
                ActionEngine.activeDefinitions(
                    actionSettingsStore.enabledIds.value,
                    actionSettingsStore.shortcutOverrides.value,
                    actionSettingsStore.userActions.value,
                )
                    .mapNotNull { definition ->
                        actionSuggestionPrefix(
                            shortcut = definition.shortcut,
                            text = text,
                            cursor = cursor,
                            minimumCharacters = minimumCharacters,
                            fromBeginning = settings.matchFromBeginning,
                        )?.let { matchedText -> PopupSuggestion.Action(definition, matchedText) }
                    }
                    .forEach { add(it) }
            }
        }.let { candidates ->
            if (showAll) {
                candidates.sortedWith(
                    compareBy<PopupSuggestion> { if (it is PopupSuggestion.TextSnippet) 0 else 1 }
                        .thenBy { it.shortcut.lowercase() },
                ).take(MAX_BROWSE_SUGGESTIONS)
            } else {
                candidates.sortedWith(
                    compareBy<PopupSuggestion> { it.shortcut.length }
                        .thenBy { if (it is PopupSuggestion.TextSnippet) 0 else 1 }
                        .thenByDescending { (it as? PopupSuggestion.TextSnippet)?.textMatch?.usageCount ?: 0L },
                ).take(MAX_SUGGESTIONS)
            }
        }
        if (!showAll && (suggestions.isEmpty() || !settings.suggestionEnabled)) {
            hideSuggestions()
            return
        }

        val anchor = createSuggestionAnchor(anchorNode, packageName)
        hideSuggestions()

        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val ui = OverlayViews(this, resolveNativeTheme(this, settings))
        val bounds = displayBounds(windowManager)
        val horizontalMargin = dp(12)
        val popupWidth = (bounds.width() * settings.suggestionWidthFraction).toInt()
            .coerceIn(dp(MIN_WIDTH_DP), (bounds.width() - horizontalMargin * 2).coerceAtLeast(dp(MIN_WIDTH_DP)))
        val listMaxHeight = dp(
            settings.suggestionMaxHeightDp.coerceIn(
                SettingsRepository.MIN_SUGGESTION_HEIGHT_DP,
                SettingsRepository.MAX_SUGGESTION_HEIGHT_DP,
            ),
        )
        val estimatedHeight = listMaxHeight + dp(72)

        val container = FrameLayout(this).apply {
            setPadding(
                dp(SuggestionOverlaySpec.HORIZONTAL_PADDING_DP),
                dp(SuggestionOverlaySpec.TOP_PADDING_DP),
                dp(SuggestionOverlaySpec.HORIZONTAL_PADDING_DP),
                dp(SuggestionOverlaySpec.BOTTOM_PADDING_DP),
            )
            background = ui.panel(SuggestionOverlaySpec.PANEL_RADIUS_DP)
            elevation = dp(8).toFloat()
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        container.addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        val handle = object : TextView(this) {
            override fun performClick(): Boolean {
                super.performClick()
                return true
            }
        }.apply {
            this.text = "⠿"
            gravity = Gravity.CENTER
            setTextColor(ui.theme.onSurfaceVariant)
            textSize = ui.scaled(19f)
            includeFontPadding = false
            setPadding(0, dp(1), 0, dp(3))
            contentDescription = getString(R.string.svc_move_popup)
        }
        val close = TextView(this).apply {
            this.text = "×"
            gravity = Gravity.CENTER
            setTextColor(ui.theme.onSurfaceVariant)
            textSize = ui.scaled(18f)
            includeFontPadding = false
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.svc_close_popup)
            background = ui.surface(9)
            setOnClickListener { hideSuggestions() }
        }
        val resize = object : TextView(this) {
            override fun performClick(): Boolean {
                super.performClick()
                return true
            }
        }.apply {
            this.text = "⤢"
            gravity = Gravity.CENTER
            setTextColor(ui.theme.onSurfaceVariant)
            textSize = ui.scaled(18f)
            includeFontPadding = false
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.svc_resize_popup)
            background = ui.surface(9)
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = BoundedScrollView(this, listMaxHeight).apply {
            isFillViewport = false
            clipToPadding = false
            addView(
                list,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        content.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        val footer = FrameLayout(this)
        handle.rotation = 90f
        footer.addView(
            handle,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        footer.addView(
            close,
            FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END or Gravity.CENTER_VERTICAL),
        )
        if (settings.suggestionResizeHandleEnabled) footer.addView(
            resize,
            FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START or Gravity.CENTER_VERTICAL),
        )
        content.addView(
            footer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(SuggestionOverlaySpec.HANDLE_HEIGHT_DP),
            ),
        )

        suggestions.forEach { suggestion ->
            val row = when (suggestion) {
                is PopupSuggestion.TextSnippet -> createSnippetSuggestionRow(
                    match = suggestion.textMatch,
                    trigger = suggestion.suggestionTrigger,
                    typed = suggestion.matchedText,
                    packageName = packageName,
                    settings = settings,
                    ui = ui,
                    browseMode = showAll,
                )
                is PopupSuggestion.Action -> createActionSuggestionRow(
                    definition = suggestion.definition,
                    typed = suggestion.matchedText,
                    settings = settings,
                    ui = ui,
                )
            }
            list.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(SuggestionOverlaySpec.ROW_GAP_DP) },
            )
        }
        container.measure(
            View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val popupHeight = container.measuredHeight.takeIf { it > 0 } ?: estimatedHeight
        handle.setOnTouchListener(
            createDragListener(
                container = container,
                handle = handle,
                windowManager = windowManager,
                bounds = bounds,
                fallbackHeight = popupHeight,
            ),
        )
        if (settings.suggestionResizeHandleEnabled) {
            resize.setOnTouchListener(
                createResizeListener(
                    container = container,
                    scroll = scroll,
                    windowManager = windowManager,
                    bounds = bounds,
                    fallbackHeight = popupHeight,
                ),
            )
        }

        val safeBottom = safeBottom(bounds)
        val defaultTop = safeTop()
        val storedBottom = when {
            settings.suggestionPositionBottom >= 0 -> settings.suggestionPositionBottom
            settings.suggestionPositionY >= 0 -> settings.suggestionPositionY + popupHeight
            else -> defaultTop + popupHeight
        }
        val params = WindowManager.LayoutParams(
            popupWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (settings.suggestionPositionX >= 0) {
                settings.suggestionPositionX
            } else {
                (bounds.width() - popupWidth) / 2
            }
            y = storedBottom - popupHeight
            x = x.coerceIn(horizontalMargin, (bounds.width() - popupWidth - horizontalMargin).coerceAtLeast(horizontalMargin))
            y = y.coerceIn(defaultTop, (safeBottom - popupHeight).coerceAtLeast(defaultTop))
        }
        runCatching {
            windowManager.addView(container, params)
            suggestionOverlay = container
            suggestionWindowParams = params
            suggestionAnchor = anchor
        }
    }

    private fun createSnippetSuggestionRow(
        match: TextMatch,
        trigger: String,
        typed: String,
        packageName: String,
        settings: AppSettings,
        ui: OverlayViews,
        browseMode: Boolean,
    ): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val verticalPadding = if (settings.suggestionCompactList) {
            SuggestionOverlaySpec.COMPACT_ROW_VERTICAL_PADDING_DP
        } else {
            SuggestionOverlaySpec.COMFORTABLE_ROW_VERTICAL_PADDING_DP
        }
        setPadding(dp(10), dp(verticalPadding), dp(10), dp(verticalPadding))
        isClickable = true
        isFocusable = true
        background = ui.surface(SuggestionOverlaySpec.ROW_RADIUS_DP)
        contentDescription = getString(R.string.svc_match_cd, trigger, matchPreview(match))
        setOnClickListener { applySuggestion(match, trigger, packageName, browseMode) }
        addView(TextView(this@ExpansionAccessibilityService).apply {
            text = highlightedShortcut(trigger, typed, settings.matchFromBeginning, ui.theme)
            setTextColor(ui.theme.onSurface)
            textSize = ui.scaled(if (settings.suggestionCompactList) 15f else 14f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (settings.suggestionCompactList) {
            if (match.label.isNotBlank()) addView(TextView(this@ExpansionAccessibilityService).apply {
                text = highlightedTemplateTokens(match.label.replace('\n', ' ').trim().take(PREVIEW_LENGTH), ui.theme)
                setTextColor(ui.theme.onSurfaceVariant)
                textSize = ui.scaled(12f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        } else {
            addView(TextView(this@ExpansionAccessibilityService).apply {
                text = highlightedTemplateTokens(match.replace.trim().take(PREVIEW_LENGTH), ui.theme)
                setTextColor(ui.theme.onSurfaceVariant)
                textSize = ui.scaled(15f)
                maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            })
        }
    }

    private fun createActionSuggestionRow(
        definition: ActionDefinition,
        typed: String,
        settings: AppSettings,
        ui: OverlayViews,
    ): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(7), dp(10), dp(7))
        isClickable = true
        isFocusable = true
        background = ui.surface(SuggestionOverlaySpec.ROW_RADIUS_DP, emphasized = true)
        contentDescription = "${(definition.label ?: getString(definition.titleRes))}, ${definition.shortcut}"
        setOnClickListener { applyActionSuggestion(definition) }

        addView(TextView(this@ExpansionAccessibilityService).apply {
            text = actionCategoryGlyph(definition.category)
            gravity = Gravity.CENTER
            setTextColor(ui.theme.onPrimaryContainer)
            textSize = ui.scaled(17f)
            background = ui.surface(9, emphasized = true)
        }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(9) })

        addView(LinearLayout(this@ExpansionAccessibilityService).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@ExpansionAccessibilityService).apply {
                text = highlightedShortcut(definition.shortcut, typed, settings.matchFromBeginning, ui.theme)
                setTextColor(ui.theme.onSecondaryContainer)
                textSize = ui.scaled(14f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            addView(TextView(this@ExpansionAccessibilityService).apply {
                text = (definition.label ?: getString(definition.titleRes))
                setTextColor(ui.theme.onSecondaryContainer)
                textSize = ui.scaled(12f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            if (!settings.suggestionCompactList) addView(TextView(this@ExpansionAccessibilityService).apply {
                text = getString(definition.descriptionRes)
                setTextColor(ui.theme.onSurfaceVariant)
                textSize = ui.scaled(12f)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun actionCategoryGlyph(category: ActionCategory): String = when (category) {
        ActionCategory.CUSTOM -> "⇄"
        ActionCategory.NUMBER -> "∑"
        ActionCategory.TEXT -> "T"
        ActionCategory.SELECTION -> "◉"
        ActionCategory.DELETION -> "⌫"
        ActionCategory.CURSOR -> "↦"
        ActionCategory.CLIPBOARD -> "▣"
        ActionCategory.ANDROID -> "◇"
        ActionCategory.EXPANDA -> "⚡"
    }

    private fun applySuggestion(
        textMatch: TextMatch,
        trigger: String,
        packageName: String,
        browseMode: Boolean = false,
    ) {
        val anchor = suggestionAnchor ?: run {
            hideSuggestions()
            return
        }
        // Drop any cached snapshot the framework may still be serving before we
        // resolve the editor; suggestion taps often arrive right after a burst
        // of keystrokes, and stale text used to make matchRange fail silently.
        clearAccessibilityCache()
        val node = findAnchoredEditor(anchor) ?: run {
            Log.d(TAG, "applySuggestion: anchored editor gone, hiding popup")
            hideSuggestions()
            return
        }
        try {
            if (!node.isEditable || coordinator.isPasswordField(node.inputType, node.isPassword)) {
                Log.d(TAG, "applySuggestion: node no longer editable, skipping")
                return
            }
            runCatching { node.refresh() }
            val text = editableText(node)
            val cursor = node.textSelectionEnd.takeIf { it in 0..text.length } ?: text.length
            val range = SuggestionApplyLocator.locate(
                text = text,
                cursor = cursor,
                trigger = trigger,
                browseMode = browseMode,
                fromBeginning = settingsRepository.settings.value.matchFromBeginning,
            ) ?: run {
                Log.d(TAG, "applySuggestion: cursor $cursor out of range for text of length ${text.length}")
                return
            }
            val currentSettings = settingsRepository.settings.value
            val match = ExpansionMatch(
                match = textMatch,
                replaceFrom = range.start,
                replaceTo = range.end,
                trailingDelimiter = "",
                matchedText = range.matchedText,
                caseText = SuggestionApplyLocator.caseText(trigger, range.matchedText),
            )
            if (textMatch.selectionMode == TemplateSelectionMode.MANUAL && textMatch.replacements.size > 1) {
                @Suppress("DEPRECATION")
                showTemplateChooser(AccessibilityNodeInfo.obtain(node), text, match, packageName, currentSettings)
                return
            }
            val rendered = renderMatch(match)
            if (rendered.requiresInput) {
                @Suppress("DEPRECATION")
                showFormOverlay(AccessibilityNodeInfo.obtain(node), text, match, rendered, packageName, currentSettings)
            } else {
                applyExpansion(node, text, match, rendered, packageName, currentSettings)
            }
        } finally {
            node.safeRecycle()
            hideSuggestions()
        }
    }

    private fun applyActionSuggestion(shownDefinition: ActionDefinition) {
        val anchor = suggestionAnchor ?: run {
            hideSuggestions()
            return
        }
        clearAccessibilityCache()
        val node = findAnchoredEditor(anchor) ?: run {
            hideSuggestions()
            return
        }
        try {
            if (!node.isEditable || coordinator.isPasswordField(node.inputType, node.isPassword)) return
            runCatching { node.refresh() }
            val currentSettings = settingsRepository.settings.value
            val enabledActions = actionSettingsStore.enabledIds.value
            if (!currentSettings.suggestionShowActions) return
            val user = actionSettingsStore.userActions.value
            val definition = ActionEngine.activeDefinitions(enabledActions, actionSettingsStore.shortcutOverrides.value, user)
                .firstOrNull { it.id == shownDefinition.id } ?: return
            val originalText = node.text?.toString() ?: ""
            val cursor = node.textSelectionEnd.takeIf { it in 0..originalText.length } ?: originalText.length
            val minimumCharacters = currentSettings.suggestionMinChars.coerceIn(1, MAX_SUGGESTION_LENGTH)
            // Same rationale as applySuggestion: never silently drop the tap. If the
            // typed prefix no longer matches, treat the tap as "insert the shortcut
            // at the caret and run the action against that".
            val typed = actionSuggestionPrefix(
                shortcut = definition.shortcut,
                text = originalText,
                cursor = cursor,
                minimumCharacters = minimumCharacters,
                fromBeginning = currentSettings.matchFromBeginning,
            )
            val commandStart = if (typed != null) cursor - typed.length else cursor
            val commandEnd = cursor
            val commandText = originalText.replaceRange(commandStart, commandEnd, definition.shortcut)
            val commandCursor = commandStart + definition.shortcut.length
            val outcome = actionEngine.execute(
                ActionContext(
                    text = commandText,
                    cursor = commandCursor,
                    selectionStart = commandCursor,
                    selectionEnd = commandCursor,
                    clipboard = readClipboardText(),
                    options = actionSettingsStore.options.value,
                ),
                enabledActionIds = setOf(definition.id),
                shortcutOverrides = mapOf(definition.id to definition.shortcut),
                user = user,
            ) ?: return
            deliverAction(node, anchor, originalText, cursor, outcome, currentSettings)
        } finally {
            node.recycle()
            hideSuggestions()
        }
    }

    private fun finishExpansion(match: TextMatch, packageName: String, settings: AppSettings) {
        if (settings.hapticFeedback) vibrate()
        // Sequential templates must advance even when usage statistics are disabled.
        scope.launch { repository.recordExpansion(match, packageName, settings.statisticsEnabled) }
    }

    private fun scheduleSuggestionValidation() {
        if (suggestionOverlay == null || suggestionAnchor == null) return
        cancelSuggestionValidation()
        val validation = Runnable { validateSuggestionAnchor() }
        suggestionValidation = validation
        mainHandler.postDelayed(validation, SUGGESTION_VALIDATION_DELAY_MS)
    }

    private fun cancelSuggestionValidation() {
        suggestionValidation?.let(mainHandler::removeCallbacks)
        suggestionValidation = null
    }

    private fun validateSuggestionAnchor() {
        suggestionValidation = null
        val anchor = suggestionAnchor ?: return
        val active = findAnchoredEditor(anchor)
        if (active == null) {
            hideSuggestions()
        } else {
            active.recycle()
        }
    }

    private fun createSuggestionAnchor(node: AccessibilityNodeInfo, packageName: String): SuggestionAnchor {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        return SuggestionAnchor(
            packageName = packageName,
            windowId = node.windowId,
            uniqueId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) node.uniqueId else null,
            viewId = node.viewIdResourceName,
            className = node.className?.toString(),
            bounds = AnchorGeometry(bounds.left, bounds.top, bounds.right, bounds.bottom),
        )
    }

    private fun findAnchoredEditor(anchor: SuggestionAnchor): AccessibilityNodeInfo? {
        val availableWindows = runCatching { windows }.getOrDefault(emptyList())
        val roots = mutableListOf<AccessibilityNodeInfo>()
        if (availableWindows.isNotEmpty()) {
            val anchorWindow = availableWindows.firstOrNull { it.id == anchor.windowId } ?: return null
            if (!anchorWindow.isActive && !anchorWindow.isFocused) return null
            anchorWindow.root?.let(roots::add)
        } else {
            rootInActiveWindow?.let(roots::add)
        }
        var matched: AccessibilityNodeInfo? = null
        roots.forEach { root ->
            if (matched == null) {
                val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (focused != null) {
                    val packageName = focused.packageName?.toString().orEmpty()
                    val candidate = createSuggestionAnchor(focused, packageName)
                    val valid = focused.isEditable &&
                        !coordinator.isPasswordField(focused.inputType, focused.isPassword) &&
                        SuggestionAnchorPolicy.shouldKeep(anchor, candidate)
                    if (valid) matched = focused else focused.recycle()
                }
            }
            root.recycle()
        }
        return matched
    }

    private fun hideSuggestions() {
        cancelSuggestionValidation()
        val overlay = suggestionOverlay
        suggestionOverlay = null
        suggestionWindowParams = null
        suggestionAnchor = null
        if (overlay != null) {
            runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(overlay) }
        }
    }

    private fun actionSuggestionPrefix(
        shortcut: String,
        text: String,
        cursor: Int,
        minimumCharacters: Int,
        fromBeginning: Boolean,
    ): String? {
        if (cursor !in 0..text.length) return null
        val beforeCursor = text.substring(0, cursor)
        val minimum = minimumCharacters.coerceIn(1, MAX_SUGGESTION_LENGTH)
        val maximum = minOf(shortcut.length, beforeCursor.length, MAX_SUGGESTION_LENGTH)
        if (maximum < minimum) return null
        for (length in maximum downTo minimum) {
            val suffix = beforeCursor.takeLast(length)
            if (SuggestionMatcher.matchRange(shortcut, suffix, fromBeginning) != null) return suffix
        }
        return null
    }

    private fun currentToken(text: String, cursor: Int): String {
        if (cursor !in 0..text.length) return ""
        val before = text.substring(0, cursor)
        val boundary = before.indexOfLast(Char::isWhitespace)
        return before.substring(boundary + 1)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** Short toast that is safe to call from background coroutines. */
    private fun showNotice(@StringRes messageRes: Int, vararg args: Any) {
        mainHandler.post {
            android.widget.Toast.makeText(this, getString(messageRes, *args), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun highlightedShortcut(
        shortcut: String,
        typed: String,
        fromBeginning: Boolean,
        theme: NativeThemeTokens,
    ): CharSequence {
        val text = SpannableString(shortcut)
        SuggestionMatcher.matchRange(shortcut, typed, fromBeginning)?.let { range ->
            text.setSpan(
                BackgroundColorSpan(theme.warningContainer),
                range.first,
                range.last + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return text
    }

    private fun highlightedTemplateTokens(value: String, theme: NativeThemeTokens): CharSequence {
        val text = SpannableString(value)
        Regex("\\{\\{[^{}]+\\}\\}|\\{[^{}]+\\}").findAll(value).forEach { match ->
            text.setSpan(BackgroundColorSpan(theme.primaryContainer), match.range.first, match.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(ForegroundColorSpan(theme.onPrimaryContainer), match.range.first, match.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return text
    }

    private fun matchPreview(match: TextMatch): String =
        match.label.ifBlank { match.replace }
            .replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(PREVIEW_LENGTH)

    private fun displayBounds(windowManager: WindowManager): Rect {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Rect(windowManager.currentWindowMetrics.bounds)
        } else {
            @Suppress("DEPRECATION")
            android.util.DisplayMetrics().also { metrics ->
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(metrics)
            }.let { metrics -> Rect(0, 0, metrics.widthPixels, metrics.heightPixels) }
        }
    }

    /** Default top edge for the suggestion popup when no position has been saved yet. */
    private fun safeTop(): Int {
        val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusInset = if (resourceId != 0) resources.getDimensionPixelSize(resourceId) else 0
        return (statusInset + dp(12)).coerceAtLeast(dp(12))
    }

    /** Keep the window above both 3-button navigation bars and gesture handles. */
    private fun safeBottom(bounds: Rect): Int {
        val resourceId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val navigationInset = (if (resourceId != 0) resources.getDimensionPixelSize(resourceId) else 0)
            .coerceAtLeast(dp(24))
        return (bounds.bottom - navigationInset - dp(14)).coerceAtLeast(dp(80))
    }

    private fun constrainSuggestionPosition(
        container: View,
        params: WindowManager.LayoutParams,
        bounds: Rect,
        fallbackHeight: Int,
    ) {
        val margin = dp(12)
        // LayoutParams changes before View.width catches up while resizing. Prefer the
        // requested window width so clamping never jumps back to the previous size.
        val width = params.width.takeIf { it > 0 }
            ?: container.measuredWidth.takeIf { it > 0 }
            ?: container.width
        val height = container.measuredHeight.takeIf { it > 0 }
            ?: container.height.takeIf { it > 0 }
            ?: fallbackHeight
        val maxX = (bounds.width() - width - margin).coerceAtLeast(margin)
        val maxY = (safeBottom(bounds) - height).coerceAtLeast(dp(12))
        params.x = params.x.coerceIn(margin, maxX)
        params.y = params.y.coerceIn(dp(12), maxY)
    }

    private fun createDragListener(
        container: View,
        handle: View,
        windowManager: WindowManager,
        bounds: Rect,
        fallbackHeight: Int,
    ): View.OnTouchListener {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        return View.OnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val params = suggestionWindowParams ?: return@OnTouchListener false
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val params = suggestionWindowParams ?: return@OnTouchListener false
                    val deltaX = event.rawX - downX
                    val deltaY = event.rawY - downY
                    if (!dragging && (kotlin.math.abs(deltaX) > touchSlop || kotlin.math.abs(deltaY) > touchSlop)) {
                        dragging = true
                        container.alpha = DRAG_ALPHA
                    }
                    if (dragging) {
                        params.x = startX + deltaX.toInt()
                        params.y = startY + deltaY.toInt()
                        constrainSuggestionPosition(container, params, bounds, fallbackHeight)
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val params = suggestionWindowParams ?: return@OnTouchListener false
                    if (dragging) {
                        container.alpha = 1f
                        constrainSuggestionPosition(container, params, bounds, fallbackHeight)
                        runCatching { windowManager.updateViewLayout(container, params) }
                        // Persist only after the gesture ends; DataStore is never written for every MOVE.
                        scope.launch {
                            settingsRepository.setSuggestionPosition(params.x, params.y, container.height)
                        }
                    } else {
                        handle.performClick()
                    }
                    dragging = false
                    true
                }

                else -> false
            }
        }
    }

    private fun createResizeListener(
        container: View,
        scroll: BoundedScrollView,
        windowManager: WindowManager,
        bounds: Rect,
        fallbackHeight: Int,
    ): View.OnTouchListener {
        var downX = 0f
        var downY = 0f
        var startWidth = 0
        var startListHeight = 0
        var fixedRight = 0
        var fixedBottom = 0
        var maximumListHeight = 0
        return View.OnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val params = suggestionWindowParams ?: return@OnTouchListener false
                    downX = event.rawX
                    downY = event.rawY
                    startWidth = params.width
                    startListHeight = scroll.maxHeightPx
                    fixedRight = params.x + params.width
                    fixedBottom = params.y + (
                        container.measuredHeight.takeIf { it > 0 }
                            ?: container.height.takeIf { it > 0 }
                            ?: fallbackHeight
                        )
                    val nonListHeight = (
                        container.measuredHeight.takeIf { it > 0 }
                            ?: container.height.takeIf { it > 0 }
                            ?: fallbackHeight
                        ) - scroll.measuredHeight
                    maximumListHeight = minOf(
                        dp(SettingsRepository.MAX_SUGGESTION_HEIGHT_DP),
                        fixedBottom - dp(12) - nonListHeight.coerceAtLeast(0),
                    ).coerceAtLeast(dp(SettingsRepository.MIN_SUGGESTION_HEIGHT_DP))
                    container.alpha = DRAG_ALPHA
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val params = suggestionWindowParams ?: return@OnTouchListener false
                    val result = SuggestionResizePolicy.resize(
                        startWidthPx = startWidth,
                        startListHeightPx = startListHeight,
                        horizontalDragPx = (event.rawX - downX).toInt(),
                        verticalDragPx = (event.rawY - downY).toInt(),
                        minWidthPx = dp(MIN_WIDTH_DP),
                        maxWidthPx = (bounds.width() - dp(24)).coerceAtLeast(dp(MIN_WIDTH_DP)),
                        minListHeightPx = dp(SettingsRepository.MIN_SUGGESTION_HEIGHT_DP),
                        maxListHeightPx = maximumListHeight,
                    )
                    scroll.setMaxHeight(result.listHeightPx)
                    params.width = result.widthPx
                    params.x = fixedRight - result.widthPx
                    container.measure(
                        View.MeasureSpec.makeMeasureSpec(result.widthPx, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    )
                    params.y = fixedBottom - container.measuredHeight.coerceAtLeast(1)
                    constrainSuggestionPosition(container, params, bounds, fallbackHeight)
                    runCatching { windowManager.updateViewLayout(container, params) }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val params = suggestionWindowParams ?: return@OnTouchListener false
                    container.alpha = 1f
                    constrainSuggestionPosition(container, params, bounds, fallbackHeight)
                    runCatching { windowManager.updateViewLayout(container, params) }
                    scope.launch {
                        settingsRepository.setSuggestionLayout(
                            params.x,
                            params.y,
                            container.measuredHeight.takeIf { it > 0 }
                                ?: container.height.takeIf { it > 0 }
                                ?: fallbackHeight,
                            params.width.toFloat() / bounds.width().coerceAtLeast(1),
                            (scroll.maxHeightPx / resources.displayMetrics.density).roundToInt(),
                        )
                    }
                    view.performClick()
                    true
                }

                else -> false
            }
        }
    }

    private class BoundedScrollView(
        context: android.content.Context,
        maxHeight: Int,
        private val exactHeight: Boolean = false,
    ) : ScrollView(context) {
        var maxHeightPx: Int = maxHeight
            private set

        fun setMaxHeight(heightPx: Int) {
            if (maxHeightPx == heightPx) return
            maxHeightPx = heightPx
            requestLayout()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val boundedHeight = MeasureSpec.makeMeasureSpec(
                maxHeightPx,
                if (exactHeight) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST,
            )
            super.onMeasure(widthMeasureSpec, boundedHeight)
        }
    }

    companion object {
        private val connected = MutableStateFlow(false)
        val isConnected = connected.asStateFlow()

        @Volatile private var activeService: WeakReference<ExpansionAccessibilityService>? = null

        /** Opens the real overlay for the currently focused editor, without requiring typed characters. */
        fun requestSuggestionOverlay(): Boolean {
            val service = activeService?.get() ?: return false
            service.mainHandler.post(service::showAllSuggestionsForFocusedInput)
            return true
        }

        /** Same notice as snippets, with Undo and View, for notes saved from other screens. False if the service is off. */
        internal fun showSavedNote(note: SavedNote): Boolean {
            val service = activeService?.get() ?: return false
            service.mainHandler.post { service.showNoteBar(note, service.settingsRepository.settings.value) }
            return true
        }

        internal fun onClipboardCaptured() {
            activeService?.get()?.let { s ->
                s.mainHandler.post(s::onClipboardCaptureComplete)
            }
        }

        internal fun onClipboardCaptureFailed() {
            activeService?.get()?.let { s ->
                s.mainHandler.post(s::onClipboardCaptureCancel)
            }
        }

        private const val TAG = "ExpandaAccessibility"
        private const val REENTRANCY_WINDOW_MS = 1_000L
        private const val CLIPBOARD_RETRY_ATTEMPTS = 4
        private const val CLIPBOARD_RETRY_DELAY_MS = 200L
        private const val CLIPBOARD_OVERLAY_TIMEOUT_MS = 800L
        private const val CLIPBOARD_OVERLAY_SETTLE_MS = 100L
        private const val SUGGESTION_VALIDATION_DELAY_MS = 140L
        private const val NOTE_BAR_MS = 6_000L
        private const val CLIPBOARD_RESTORE_DELAY_MS = 250L
        /** Two frames at 60 Hz — enough for Blink to finish applying ACTION_SET_TEXT. */
        private const val WEBVIEW_SELECTION_RETRY_DELAY_MS = 32L
        private const val MAX_SUGGESTIONS = 24
        private const val MAX_BROWSE_SUGGESTIONS = 200
        private const val MAX_SUGGESTION_LENGTH = 32
        private const val PREVIEW_LENGTH = 220
        private const val DRAG_ALPHA = 0.55f
        private const val MIN_WIDTH_DP = 180
        /** MainActivity may consume this extra to open its snippet editor. */
        const val EXTRA_OPEN_NEW_SNIPPET = "dev.diego.expanda.OPEN_NEW_SNIPPET"

    }
}
