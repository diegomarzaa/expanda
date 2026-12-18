package dev.diego.expanda.service

import android.content.ClipDescription
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.engine.TemplateRenderer
import dev.diego.expanda.plugin.BuiltInPlugins
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Minimal zero-QWERTY utility IME ("Helper IME Bridge").
 *
 * Designed strictly for opt-in rich paste (`commitContent` for Image Snippets) and one-tap
 * clipboard/snippet insertion alongside the user's primary daily keyboard.
 */
class ExpandaHelperImeService : InputMethodService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private lateinit var stripContainer: LinearLayout

    private val app by lazy { application as ExpandaApplication }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(0xFF1C1B1F.toInt())
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "Expanda Helper"
            textSize = 14f
            setTextColor(0xFFE6E1E5.toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val switchImeBtn = Button(this).apply {
            text = "Switch Keyboard"
            setOnClickListener { switchBackToPrimaryKeyboard() }
        }
        header.addView(title)
        header.addView(switchImeBtn)
        root.addView(header)

        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        stripContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(2))
        }
        scroll.addView(stripContainer)
        root.addView(scroll)

        observeContent()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        rebuildStrip(info)
    }

    override fun onDestroy() {
        collectJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun observeContent() {
        collectJob?.cancel()
        collectJob = scope.launch {
            app.matchRepository.matches.collectLatest {
                rebuildStrip(currentInputEditorInfo)
            }
        }
    }

    private fun rebuildStrip(editorInfo: EditorInfo?) {
        if (!::stripContainer.isInitialized) return
        stripContainer.removeAllViews()

        val clipboardLatest = app.clipboardRepository.entries.value.firstOrNull()?.text
        if (!clipboardLatest.isNullOrBlank()) {
            addChip("Paste: ${clipboardLatest.take(22)}") {
                commitPlainText(clipboardLatest)
            }
        }

        val imagesEnabled = app.pluginRegistry.isEnabled(BuiltInPlugins.IMAGE_SNIPPETS)
        val matches = app.matchRepository.matches.value.filter { it.enabled && it.runsOnAndroid }

        if (imagesEnabled) {
            matches.filter { !it.imagePath.isNullOrBlank() }.take(8).forEach { match ->
                val label = match.label.ifBlank { match.trigger }
                addChip("Img: $label") {
                    commitImageMatch(match, editorInfo)
                }
            }
        }

        matches.take(12).forEach { match ->
            val label = match.label.ifBlank { match.trigger }
            addChip(label) {
                val rendered = TemplateRenderer(
                    clipboard = { app.clipboardMonitor.cachedText.orEmpty() },
                    pluginVariableResolver = app.pluginRegistry::resolveVariable,
                ).render(match, globalVariables = app.settingsRepository.settings.value.globalVariables)
                commitPlainText(rendered.text)
            }
        }
    }

    private fun commitPlainText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun commitImageMatch(match: TextMatch, editorInfo: EditorInfo?) {
        val imagePath = match.imagePath ?: return
        val contentUri = app.pluginRegistry.imageStore.contentUriFor(imagePath)
        if (contentUri == null) {
            Toast.makeText(this, "Image file missing", Toast.LENGTH_SHORT).show()
            return
        }
        val ic = currentInputConnection
        val acceptedMimeTypes = if (editorInfo != null) {
            EditorInfoCompat.getContentMimeTypes(editorInfo)
        } else {
            emptyArray()
        }
        val supportsPng = acceptedMimeTypes.any { ClipDescription.compareMimeTypes("image/png", it) }
        if (ic != null && editorInfo != null && supportsPng) {
            val contentInfo = InputContentInfoCompat(
                contentUri,
                ClipDescription(match.label.ifBlank { match.trigger }, arrayOf("image/png")),
                null,
            )
            val flags = InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION
            if (InputConnectionCompat.commitContent(ic, editorInfo, contentInfo, flags, null)) {
                return
            }
        }
        // Graceful fallback: copy FileProvider URI to clipboard for manual paste.
        app.clipboardMonitor.markSelfWrite(contentUri.toString())
        app.pluginRegistry.imageStore.copyImageToClipboard(imagePath, match.label.ifBlank { match.trigger })
        Toast.makeText(this, "App rejected commitContent; image copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun switchBackToPrimaryKeyboard() {
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { switchToPreviousInputMethod() }.getOrDefault(false)
        } else {
            false
        }
        if (!switched) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
        }
    }

    private fun addChip(text: String, onClick: () -> Unit) {
        val btn = Button(this).apply {
            this.text = text
            isAllCaps = false
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { rightMargin = dp(6) }
        }
        stripContainer.addView(btn)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
