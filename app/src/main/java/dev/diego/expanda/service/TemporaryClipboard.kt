package dev.diego.expanda.service

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import dev.diego.expanda.data.ClipboardMonitor
import java.util.UUID

private const val PASTE_ID = "dev.diego.expanda.PASTE_ID"

/** Android may hide the user's clipboard from background services. Never overwrite it
 * unless we have a readable backup, and never restore over a newer user copy. */
internal fun withTemporaryClipboard(
    manager: ClipboardManager,
    text: String,
    monitor: ClipboardMonitor,
    schedule: (() -> Unit) -> Boolean,
    paste: () -> Boolean,
): Boolean {
    val previous = runCatching { manager.primaryClip }.getOrNull() ?: return false
    if (previous.itemCount == 0 || monitor.isSensitiveDescription(previous.description) ||
        previous.description.extras?.containsKey(PASTE_ID) == true
    ) return false

    val id = UUID.randomUUID().toString()
    val temporary = ClipData.newPlainText("Expanda replacement", text).apply {
        description.extras = PersistableBundle().apply {
            putString(PASTE_ID, id)
            putBoolean(ClipboardMonitor.EXTRA_IS_SENSITIVE_COMPAT, true)
        }
    }
    fun stillOwned() = manager.primaryClipDescription?.extras?.getString(PASTE_ID) == id
    fun restore() {
        runCatching {
            if (stillOwned()) {
                previous.getItemAt(0).text?.let { monitor.markSelfWrite(it.toString()) }
                manager.setPrimaryClip(previous)
            }
        }
    }

    var pasted = false
    try {
        manager.setPrimaryClip(temporary)
        pasted = stillOwned() && paste()
    } catch (_: RuntimeException) {
        return false
    } finally {
        if (!pasted || !schedule(::restore)) restore()
    }
    return pasted
}
