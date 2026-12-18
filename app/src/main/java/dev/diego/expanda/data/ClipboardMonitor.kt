package dev.diego.expanda.data

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.util.Log

/**
 * Keeps the latest readable clipboard text in memory so template expansion can
 * substitute `{{clipboard}}` cleanly while skipping password-manager sensitive
 * clips (`EXTRA_IS_SENSITIVE`) and Expanda's own internal clipboard writes.
 */
class ClipboardMonitor(
    private val context: Context,
    private val historyEnabled: () -> Boolean = { true },
    private val historyWriter: (String) -> Unit = {},
) {
    @Volatile var cachedText: String? = null
        private set

    @Volatile private var cachedAt: Long = 0L
    @Volatile private var lastSelfWriteText: String? = null
    @Volatile private var lastSelfWriteExpiresAt: Long = 0L

    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null

    fun start() {
        if (listener != null) return
        val manager = clipboardManager()
        val callback = ClipboardManager.OnPrimaryClipChangedListener {
            invalidateCache()
            if (historyEnabled()) tryRead(manager)
        }
        listener = callback
        manager.addPrimaryClipChangedListener(callback)
    }

    fun stop() {
        val callback = listener ?: return
        runCatching { clipboardManager().removePrimaryClipChangedListener(callback) }
        listener = null
    }

    /** Marks a clipboard write triggered by Expanda itself so it isn't recorded to history. */
    fun markSelfWrite(text: String, ttlMillis: Long = SELF_WRITE_TTL_MS) {
        lastSelfWriteText = text
        lastSelfWriteExpiresAt = System.currentTimeMillis() + ttlMillis
    }

    /** Attempt a live read and cache the result (unless flagged sensitive). */
    fun capture(manager: ClipboardManager = clipboardManager()): String? {
        invalidateCache()
        val result = tryRead(manager)
        Log.d(TAG, "capture: ${result?.let { "${it.length} chars" } ?: "null"}")
        return result
    }

    /**
     * Best-effort clipboard text for template expansion.
     *
     * Returns null when the live read fails AND the cache is older than
     * [FRESH_CACHE_WINDOW_MS] — the caller should trigger a clipboard capture overlay.
     */
    fun resolve(manager: ClipboardManager = clipboardManager()): String? {
        tryRead(manager)?.let { return it }

        if (cachedText != null && System.currentTimeMillis() - cachedAt < FRESH_CACHE_WINDOW_MS) {
            Log.d(TAG, "resolve: returning recently cached text (${cachedText?.length} chars)")
            return cachedText
        }

        Log.d(TAG, "resolve: cache stale or empty, returning null to trigger capture")
        return null
    }

    private fun invalidateCache() {
        cachedText = null
        cachedAt = 0L
    }

    private fun tryRead(manager: ClipboardManager): String? {
        val clip = runCatching { manager.primaryClip }.getOrNull() ?: return null
        // A readable new clip supersedes even a very recent cached value.
        invalidateCache()
        if (clip.itemCount == 0) return null
        val desc = clip.description
        if (isSensitiveDescription(desc)) {
            Log.d(TAG, "Ignoring sensitive clipboard item")
            return null
        }
        if (desc != null &&
            !desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) &&
            !desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) &&
            !desc.hasMimeType("text/*")
        ) return null
        val text = runCatching { clip.getItemAt(0).coerceToText(context)?.toString() }.getOrNull()
        if (text.isNullOrBlank()) return null

        val now = System.currentTimeMillis()
        if (now <= lastSelfWriteExpiresAt && text == lastSelfWriteText) {
            cachedText = text
            cachedAt = now
            return text
        }

        cachedText = text
        cachedAt = now
        if (historyEnabled()) runCatching { historyWriter(text) }
            .onFailure { Log.w(TAG, "Failed to persist clipboard history", it) }
        return text
    }

    internal fun isSensitiveDescription(desc: ClipDescription?): Boolean {
        val extras = desc?.extras ?: return false
        val api33Key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ClipDescription.EXTRA_IS_SENSITIVE
        } else {
            EXTRA_IS_SENSITIVE_COMPAT
        }
        return extras.getBoolean(api33Key, false) || extras.getBoolean(EXTRA_IS_SENSITIVE_COMPAT, false)
    }

    private fun clipboardManager(): ClipboardManager =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    companion object {
        private const val TAG = "ClipboardMonitor"
        private const val FRESH_CACHE_WINDOW_MS = 5_000L
        private const val SELF_WRITE_TTL_MS = 3_000L
        internal const val EXTRA_IS_SENSITIVE_COMPAT = "android.content.extra.IS_SENSITIVE"
    }
}
