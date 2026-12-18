package dev.diego.expanda.plugin

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class QuickCaptureResult(
    val targetName: String,
    val resolvedFileName: String,
    val writtenToSaf: Boolean,
)

/**
 * Appends timestamped Markdown notes directly to a linked SAF vault folder (Obsidian / Logseq),
 * an internal offline scratch vault, or Android Share when no folder is linked.
 */
class QuickCaptureExecutor(
    private val context: Context,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val internalVaultDir = File(context.filesDir, "quick-capture")

    fun appendNote(
        noteText: String,
        target: CaptureTargetConfig,
    ): Result<QuickCaptureResult> = runCatching {
        val cleaned = noteText.trim()
        require(cleaned.isNotEmpty()) { "Note cannot be empty" }

        val today = LocalDate.now(clock)
        val time = LocalTime.now(clock)
        val fileName = sanitizeFileName(
            target.fileNameTemplate
                .replace("{date}", today.format(DateTimeFormatter.ISO_LOCAL_DATE))
                .replace("{year}", today.year.toString())
                .replace("{month}", today.monthValue.toString().padStart(2, '0')),
        )
        val line = if (target.appendTimestamp) {
            "- ${time.format(TIME_FORMAT)} $cleaned\n"
        } else {
            "- $cleaned\n"
        }

        val treeUri = target.treeUri?.takeIf(String::isNotBlank)?.let(Uri::parse)
        if (treeUri != null) {
            val wroteSaf = appendToSafFolder(treeUri, fileName, line)
            return@runCatching QuickCaptureResult(target.name, fileName, wroteSaf)
        }

        internalVaultDir.mkdirs()
        val dest = File(internalVaultDir, fileName)
        dest.appendText(line, Charsets.UTF_8)
        QuickCaptureResult(target.name, fileName, writtenToSaf = false)
    }

    fun listInternalNotes(): List<File> =
        if (!internalVaultDir.exists()) emptyList()
        else internalVaultDir.listFiles()?.filter(File::isFile)?.sortedByDescending { it.lastModified() }.orEmpty()

    fun shareNote(noteText: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_TEXT, noteText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(send, "Send Quick Capture").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun appendToSafFolder(treeUri: Uri, fileName: String, line: String): Boolean {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

        var targetDocUri: Uri? = null
        resolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                if (cursor.getString(nameIdx) == fileName) {
                    targetDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(idIdx))
                    break
                }
            }
        }
        if (targetDocUri == null) {
            targetDocUri = DocumentsContract.createDocument(resolver, rootDocUri, "text/markdown", fileName)
                ?: throw IllegalStateException("Could not create '$fileName' in linked folder")
        }

        val docUri = targetDocUri ?: throw IllegalStateException("Could not resolve '$fileName'")
        val existingText = runCatching {
            resolver.openInputStream(docUri)?.use { stream ->
                stream.readBytes().toString(Charsets.UTF_8)
            }
        }.getOrNull().orEmpty()

        val separator = if (existingText.isEmpty() || existingText.endsWith("\n")) "" else "\n"
        val updated = existingText + separator + line
        resolver.openOutputStream(docUri, "wt")?.use { stream ->
            stream.write(updated.toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("Could not write to '$fileName'")
        return true
    }

    private fun sanitizeFileName(raw: String): String {
        val leaf = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[<>:\"|?*\\x00-\\x1F]"), "-")
            .trim()
            .ifBlank { "Capture.md" }
        return if (leaf.endsWith(".md", true) || leaf.endsWith(".txt", true)) leaf else "$leaf.md"
    }

    companion object {
        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
