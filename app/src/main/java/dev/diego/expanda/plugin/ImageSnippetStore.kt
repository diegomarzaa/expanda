package dev.diego.expanda.plugin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import java.io.File

/**
 * Local PNG image storage for the experimental Image Snippets module.
 *
 * Adapted cleanly from the local-PNG + FileProvider clipboard + portable Base64 backup design
 * demonstrated in `barccelo/expanda` (GPLv3).
 */
class ImageSnippetStore(private val context: Context) {
    private val imageDir = File(context.filesDir, IMAGE_DIR_NAME)

    fun savePng(fileNameHint: String, pngBytes: ByteArray): Result<String> = runCatching {
        require(pngBytes.isNotEmpty() && pngBytes.size <= MAX_IMAGE_BYTES) {
            "Image exceeds 2 MB safety limit"
        }
        val cleanName = safeFileName(fileNameHint)
        imageDir.mkdirs()
        val dest = File(imageDir, cleanName)
        dest.writeBytes(pngBytes)
        cleanName
    }

    fun resolveFile(relativeName: String): File? {
        val clean = safeFileName(relativeName)
        val file = File(imageDir, clean)
        return file.takeIf { it.isFile }
    }

    fun contentUriFor(relativeName: String): Uri? {
        val file = resolveFile(relativeName) ?: return null
        val authority = "${context.packageName}.pluginimages"
        return runCatching { FileProvider.getUriForFile(context, authority, file) }.getOrNull()
    }

    fun copyImageToClipboard(relativeName: String, label: String = "Expanda image"): Uri? {
        val uri = contentUriFor(relativeName) ?: return null
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, label, uri))
        return uri
    }

    fun deleteImage(relativeName: String): Boolean {
        val file = resolveFile(relativeName) ?: return false
        return file.delete()
    }

    fun pruneUnreferenced(referencedNames: Set<String>): Int {
        if (!imageDir.exists()) return 0
        val cleanRefs = referencedNames.map(::safeFileName).toSet()
        var deleted = 0
        imageDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in cleanRefs && file.delete()) {
                deleted++
            }
        }
        return deleted
    }

    fun exportBase64Map(referencedNames: Set<String>): Map<String, String> {
        val result = linkedMapOf<String, String>()
        referencedNames.forEach { raw ->
            val clean = safeFileName(raw)
            val file = resolveFile(clean) ?: return@forEach
            val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            result[clean] = encoded
        }
        return result
    }

    fun importBase64Map(encodedByName: Map<String, String>): Int {
        var count = 0
        encodedByName.forEach { (name, base64) ->
            val decoded = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull() ?: return@forEach
            if (savePng(name, decoded).isSuccess) count++
        }
        return count
    }

    private fun safeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^a-zA-Z0-9._-]+"), "-")
            .trim('-')
            .ifBlank { "snippet-image.png" }
        return if (base.endsWith(".png", true)) base else "$base.png"
    }

    companion object {
        const val IMAGE_DIR_NAME = "plugin-images"
        const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
    }
}
