package dev.diego.expanda.plugin

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import androidx.core.content.FileProvider
import java.io.File
import java.time.Clock
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class QuickCaptureResult(
    val note: SavedNote,
    val writtenToSaf: Boolean,
) {
    val targetName: String get() = note.targetName
    val resolvedFileName: String get() = note.path
}

/** One entry of the recent notes list. With [error] the note was not saved and [text] is its only copy. */
data class SavedNote(
    val id: String,
    val savedAt: Long,
    val targetId: String,
    val targetName: String,
    val treeUri: String?,
    val path: String,
    /** What the user wrote. */
    val text: String,
    /** What was written to the file. */
    val block: String,
    val createdFile: Boolean = false,
    val error: String? = null,
)

/**
 * Saves quick notes to a Markdown file in a linked folder or in Expanda's private storage, and keeps
 * a short list of recent ones so they can be opened, undone or retried.
 */
class QuickCaptureExecutor(
    private val context: Context,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val internalVaultDir = File(context.filesDir, "quick-capture")
    private val recentFile = AtomicFile(File(context.filesDir, "quick-capture-recent.json"))
    private val lock = Any()

    private val mutableRecent = MutableStateFlow(readRecent())
    /** Newest first. */
    val recentNotes: StateFlow<List<SavedNote>> = mutableRecent.asStateFlow()

    fun appendNote(noteText: String, target: CaptureTargetConfig): Result<QuickCaptureResult> = synchronized(lock) {
        val text = noteText.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("Note cannot be empty"))
        val now = LocalDateTime.now(clock)
        val draft = SavedNote(
            id = java.util.UUID.randomUUID().toString(),
            savedAt = clock.millis(),
            targetId = target.id,
            targetName = target.name,
            treeUri = target.treeUri?.takeIf(String::isNotBlank),
            path = NoteFormat.filePath(target.fileNameTemplate, now),
            text = text,
            block = NoteFormat.render(target.format, text, now),
        )
        runCatching {
            val file = open(draft, create = true) ?: error("Could not open '${draft.path}'")
            val existing = file.read()
            file.write(NoteFormat.insert(existing, draft.block, target.placement, target.heading), existing)
            QuickCaptureResult(draft.copy(createdFile = file.created), writtenToSaf = draft.treeUri != null)
        }.onSuccess { remember(it.note) }
            .onFailure { remember(draft.copy(error = it.message ?: it.javaClass.simpleName)) }
    }

    /** Saves a failed note again; the failed entry goes away only when that works. */
    fun retry(note: SavedNote, target: CaptureTargetConfig): Result<QuickCaptureResult> = synchronized(lock) {
        val result = appendNote(note.text, target)
        // Either way there is a fresh entry for this text now.
        forget(note)
        result
    }

    /** Takes a saved note out of its file again. Fails if the note was edited or moved since. */
    fun undo(note: SavedNote): Result<Unit> = synchronized(lock) {
        runCatching {
            val file = open(note, create = false) ?: error("'${note.path}' is not there any more")
            val content = file.read()
            val without = NoteFormat.remove(content, note.block) ?: error("The note has changed since it was saved")
            if (note.createdFile && without.isBlank()) file.delete() else file.write(without, content)
            forget(note)
        }
    }

    /** Removes an entry from the recent list. The file is not touched. */
    fun forget(note: SavedNote) = synchronized(lock) {
        storeRecent(mutableRecent.value.filterNot { it.id == note.id })
    }

    /** Empties the recent list, except for notes that were never saved. */
    fun clearSavedFromRecent() = synchronized(lock) { storeRecent(mutableRecent.value.filter { it.error != null }) }

    fun clearRecent() = synchronized(lock) { storeRecent(emptyList()) }

    fun listInternalNotes(): List<File> = internalVaultDir.walkTopDown()
        .filter { it.isFile && (it.extension.equals("md", true) || it.extension.equals("txt", true)) }
        .sortedByDescending(File::lastModified)
        .toList()

    fun internalPath(file: File): String = file.relativeTo(internalVaultDir).invariantSeparatorsPath

    /** File of a note kept inside Expanda, or null if it is in a linked folder or gone. */
    fun internalFile(note: SavedNote): File? =
        if (note.treeUri != null) null else File(internalVaultDir, note.path).takeIf(File::isFile)

    /** Shows the file of a note in the user's editor. False when it is gone or no app can open it. */
    fun open(note: SavedNote): Boolean {
        val uri = runCatching {
            if (note.treeUri != null) findDocument(Uri.parse(note.treeUri), note.path)
            else internalFile(note)?.let { FileProvider.getUriForFile(context, "${context.packageName}.pluginimages", it) }
        }.getOrNull() ?: return false
        // Plain text editors often do not declare Markdown.
        return listOf("text/markdown", "text/plain").any { type ->
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                            Intent.FLAG_ACTIVITY_NEW_TASK,
                    ),
                )
            }.isSuccess
        }
    }

    // ── Files ───────────────────────────────────────────────────────────

    private interface NoteFile {
        val created: Boolean
        fun read(): String
        /** Replaces the content, going back to [previous] if the new one cannot be written. */
        fun write(content: String, previous: String)
        fun delete()
    }

    private fun open(note: SavedNote, create: Boolean): NoteFile? =
        note.treeUri?.let { openDocument(Uri.parse(it), note.path, create) } ?: run {
            if (note.treeUri != null) return null
            val file = File(internalVaultDir, note.path)
            val existed = file.isFile
            if (!existed && !create) null else InternalNoteFile(file, created = !existed)
        }

    private class InternalNoteFile(private val file: File, override val created: Boolean) : NoteFile {
        override fun read(): String = if (file.isFile) decode(file.readBytes(), file.name) else ""

        override fun write(content: String, previous: String) {
            file.parentFile?.mkdirs()
            val atomic = AtomicFile(file)
            val stream = atomic.startWrite()
            try {
                stream.write(content.toByteArray(Charsets.UTF_8))
                atomic.finishWrite(stream)
            } catch (failure: Throwable) {
                atomic.failWrite(stream)
                throw failure
            }
        }

        override fun delete() {
            file.delete()
        }
    }

    private inner class DocumentNoteFile(
        private val uri: Uri,
        private val name: String,
        override val created: Boolean,
    ) : NoteFile {
        /** A file that cannot be read must never be written: the note would replace all of it. */
        override fun read(): String {
            val stream = context.contentResolver.openInputStream(uri) ?: error("Could not read '$name'")
            return decode(stream.use { it.readBytes() }, name)
        }

        override fun write(content: String, previous: String) {
            try {
                writeText(content)
                check(read() == content) { "'$name' was not saved completely" }
            } catch (failure: Throwable) {
                runCatching { writeText(previous) }
                throw failure
            }
        }

        override fun delete() {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }

        private fun writeText(content: String) {
            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Could not write '$name'")
            stream.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        }
    }

    private fun openDocument(tree: Uri, path: String, create: Boolean): NoteFile? {
        findDocument(tree, path)?.let { return DocumentNoteFile(it, path, created = false) }
        if (!create) return null
        val resolver = context.contentResolver
        val parts = path.split('/')
        var directory = rootOf(tree)
        parts.dropLast(1).forEach { name ->
            directory = child(tree, directory, name)
                ?: DocumentsContract.createDocument(resolver, directory, DocumentsContract.Document.MIME_TYPE_DIR, name)
                ?: error("Could not create the folder '$name'")
        }
        val uri = DocumentsContract.createDocument(resolver, directory, "text/markdown", parts.last())
            ?: error("Could not create '$path'")
        return DocumentNoteFile(uri, path, created = true)
    }

    private fun findDocument(tree: Uri, path: String): Uri? =
        path.split('/').fold(rootOf(tree) as Uri?) { parent, name -> parent?.let { child(tree, it, name) } }

    private fun rootOf(tree: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun child(tree: Uri, parent: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        // No cursor means the folder could not be read, which is not the same as "no such file".
        val cursor = context.contentResolver.query(children, columns, null, null, null)
            ?: error("Could not read the linked folder")
        cursor.use {
            while (it.moveToNext()) {
                if (it.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
            }
        }
        return null
    }

    // ── Recent notes ────────────────────────────────────────────────────

    private fun remember(note: SavedNote) {
        var saved = 0
        storeRecent((listOf(note) + mutableRecent.value).filter { it.error != null || ++saved <= MAX_RECENT })
    }

    private fun storeRecent(notes: List<SavedNote>) {
        mutableRecent.value = notes
        val json = JSONArray().apply {
            notes.forEach { note ->
                put(
                    JSONObject()
                        .put("id", note.id)
                        .put("savedAt", note.savedAt)
                        .put("targetId", note.targetId)
                        .put("targetName", note.targetName)
                        .putOpt("treeUri", note.treeUri)
                        .put("path", note.path)
                        .put("text", note.text)
                        .put("block", note.block)
                        .put("createdFile", note.createdFile)
                        .putOpt("error", note.error),
                )
            }
        }
        runCatching {
            val stream = recentFile.startWrite()
            try {
                stream.write(json.toString().toByteArray(Charsets.UTF_8))
                recentFile.finishWrite(stream)
            } catch (failure: Throwable) {
                recentFile.failWrite(stream)
                throw failure
            }
        }
    }

    private fun readRecent(): List<SavedNote> = runCatching {
        val json = JSONArray(recentFile.readFully().toString(Charsets.UTF_8))
        List(json.length()) { index ->
            val item = json.getJSONObject(index)
            SavedNote(
                id = item.getString("id"),
                savedAt = item.getLong("savedAt"),
                targetId = item.getString("targetId"),
                targetName = item.getString("targetName"),
                treeUri = item.optString("treeUri").takeIf(String::isNotBlank),
                path = item.getString("path"),
                text = item.getString("text"),
                block = item.getString("block"),
                createdFile = item.optBoolean("createdFile"),
                error = item.optString("error").takeIf(String::isNotBlank),
            )
        }
    }.getOrDefault(emptyList())

    private companion object {
        const val MAX_RECENT = 30

        /** Refuses other encodings: writing them back as UTF-8 would damage the file. */
        fun decode(bytes: ByteArray, name: String): String {
            val text = bytes.toString(Charsets.UTF_8)
            check(text.toByteArray(Charsets.UTF_8).contentEquals(bytes)) { "'$name' is not a UTF-8 text file" }
            return text
        }
    }
}
