package dev.diego.expanda.ui.notes

import android.content.Intent
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.packs.SnippetConflictChoice
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.NoteFormat
import dev.diego.expanda.plugin.QuickCaptureResult
import dev.diego.expanda.plugin.SavedNote
import dev.diego.expanda.ui.MainViewModel
import dev.diego.expanda.ui.localFolderName
import dev.diego.expanda.ui.settings.SettingsRow
import dev.diego.expanda.ui.settings.SettingsSectionTitle
import dev.diego.expanda.ui.settings.SettingsSwitchRow
import dev.diego.expanda.service.QuickNoteTileService
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val NOTES_PACK = "quick_capture_notes"
private const val VISIBLE_RECENT = 8
private const val MAX_SHARED_TEXT = 100_000

/** Quick notes in one place: write one, see where they can be written, choose destinations and review the last ones. */
@Composable
internal fun QuickNotesPanel(
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    /** Null while the command palette is off or has no trigger. */
    paletteTrigger: String?,
    reservedTriggers: Collection<String>,
    onOpenPalette: () -> Unit,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val targets by viewModel.captureTargets.collectAsState()
    val recent by viewModel.recentNotes.collectAsState()
    val packs by viewModel.snippetPackCatalog.collectAsState()
    val menus by viewModel.noteMenus.collectAsState()
    val context = LocalContext.current
    // Holds the id being edited, or NEW_DESTINATION.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var openNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var openFile by remember { mutableStateOf<File?>(null) }
    val internalFiles by produceState(emptyList<File>(), recent) { value = viewModel.internalNoteFiles() }

    fun message(text: String) {
        scope.launch { snackbarHostState.showSnackbar(text) }
    }

    fun showSaved(result: Result<QuickCaptureResult>) {
        scope.launch {
            val note = result.getOrNull()?.note
            if (note == null) {
                snackbarHostState.showSnackbar(resources.getString(R.string.qn_failed_here))
                return@launch
            }
            val action = snackbarHostState.showSnackbar(
                message = resources.getString(R.string.svc_saved_to, note.targetName),
                actionLabel = resources.getString(R.string.ui_undo),
                duration = SnackbarDuration.Short,
            )
            if (action == SnackbarResult.ActionPerformed) {
                viewModel.undoNote(note) { undone ->
                    message(resources.getString(if (undone.isSuccess) R.string.svc_note_undone else R.string.svc_note_undo_failed))
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        NoteComposer(targets = targets, onSave = { text, target, done ->
            viewModel.saveNote(text, target) { result ->
                done()
                showSaved(result)
            }
        })

        SettingsSectionTitle(stringResource(R.string.qn_section_use))
        SettingsRow(
            icon = Icons.Default.Keyboard,
            title = stringResource(R.string.qn_use_typing),
            summary = paletteTrigger?.let { stringResource(R.string.qn_use_typing_body, it) }
                ?: stringResource(R.string.qn_use_typing_off),
            onClick = if (paletteTrigger == null) onOpenPalette else null,
        )
        packs.entries.firstOrNull { it.pack.id == NOTES_PACK }?.let { entry ->
            SettingsRow(
                icon = Icons.AutoMirrored.Filled.List,
                title = stringResource(R.string.qn_use_snippets),
                summary = entry.triggers.joinToString("   "),
                trailing = {
                    if (entry.installed) {
                        Icon(
                            Icons.Default.Check,
                            stringResource(R.string.qn_added),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        TextButton(onClick = {
                            viewModel.installSnippetPacks(listOf(entry.pack), SnippetConflictChoice.entries.first { it.strategy == dev.diego.expanda.data.ImportConflictStrategy.SKIP_EXISTING }) { result ->
                                message(resources.getString(if (result.isSuccess) R.string.qn_snippets_added else R.string.snp_pack_failed))
                            }
                        }) { Text(stringResource(R.string.qn_add)) }
                    }
                },
            )
        }

        SettingsSwitchRow(
            icon = Icons.Default.TextFields,
            title = stringResource(R.string.qn_use_selection),
            summary = stringResource(R.string.qn_use_selection_body),
            checked = menus.selectedText,
            onCheckedChange = { viewModel.setNoteMenus(menus.copy(selectedText = it)) },
        )
        SettingsSwitchRow(
            icon = Icons.Default.Share,
            title = stringResource(R.string.qn_use_share),
            summary = stringResource(R.string.qn_use_share_body),
            checked = menus.share,
            onCheckedChange = { viewModel.setNoteMenus(menus.copy(share = it)) },
        )
        SettingsRow(
            icon = Icons.Default.Dashboard,
            title = stringResource(R.string.qn_use_tile),
            summary = stringResource(R.string.qn_use_tile_body),
            trailing = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                { TextButton(onClick = { QuickNoteTileService.requestAdd(context) }) { Text(stringResource(R.string.qn_add)) } }
            } else {
                null
            },
        )

        SettingsSectionTitle(stringResource(R.string.qn_section_destinations))
        targets.forEachIndexed { index, target ->
            SettingsRow(
                icon = if (target.treeUri == null) Icons.Default.PhoneAndroid else Icons.Default.Folder,
                title = if (index == 0 && targets.size > 1) stringResource(R.string.qn_main, target.name) else target.name,
                summary = destinationSummary(target),
                onClick = { editing = target.id },
            )
        }
        SettingsRow(
            icon = Icons.Default.Add,
            title = stringResource(R.string.qn_new_destination),
            onClick = { editing = NEW_DESTINATION },
        )

        if (recent.isNotEmpty()) {
            SettingsSectionTitle(stringResource(R.string.qn_section_recent))
            (recent.filter { it.error != null } + recent.filter { it.error == null }).take(VISIBLE_RECENT).forEach { note ->
                SettingsRow(
                    icon = if (note.error != null) Icons.Default.Warning else Icons.Default.Edit,
                    title = note.text.lineSequence().first().take(80),
                    summary = if (note.error != null) stringResource(R.string.qn_not_saved) else noteDetail(note),
                    destructive = note.error != null,
                    onClick = { openNoteId = note.id },
                )
            }
            if (recent.any { it.error == null }) {
                TextButton(onClick = viewModel::clearRecentNotes, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(R.string.qn_clear_recent))
                }
            }
        }

        if (internalFiles.isNotEmpty()) {
            SettingsSectionTitle(stringResource(R.string.qn_section_files))
            internalFiles.forEach { file ->
                SettingsRow(
                    icon = Icons.Default.PhoneAndroid,
                    title = viewModel.internalNotePath(file),
                    summary = relativeTime(file.lastModified()),
                    onClick = { openFile = file },
                )
            }
        }
    }

    editing?.let { id ->
        DestinationEditor(
            initial = targets.firstOrNull { it.id == id },
            targets = targets,
            reservedTriggers = reservedTriggers,
            onDismiss = { editing = null },
            onSave = { updated ->
                viewModel.saveCaptureTargets(updated)
                editing = null
            },
        )
    }

    recent.firstOrNull { it.id == openNoteId }?.let { note ->
        NoteDialog(
            note = note,
            onDismiss = { openNoteId = null },
            onOpen = {
                val file = viewModel.internalNoteFile(note)
                openNoteId = null
                if (file != null) openFile = file
                else viewModel.openNote(note) { opened -> if (!opened) message(resources.getString(R.string.svc_note_no_app)) }
            },
            onUndo = {
                openNoteId = null
                viewModel.undoNote(note) { undone ->
                    message(resources.getString(if (undone.isSuccess) R.string.svc_note_undone else R.string.svc_note_undo_failed))
                }
            },
            onRetry = {
                openNoteId = null
                val target = targets.firstOrNull { it.id == note.targetId } ?: targets.first()
                viewModel.retryNote(note, target, ::showSaved)
            },
            onDiscard = {
                openNoteId = null
                viewModel.forgetNote(note)
            },
        )
    }

    openFile?.let { file -> InternalNoteDialog(file, viewModel.internalNotePath(file)) { openFile = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteComposer(
    targets: List<CaptureTargetConfig>,
    onSave: (String, CaptureTargetConfig, done: () -> Unit) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var targetId by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val target = targets.firstOrNull { it.id == targetId } ?: targets.firstOrNull() ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(stringResource(R.string.svc_note_hint)) },
            minLines = 2,
            maxLines = 8,
            readOnly = saving,
            modifier = Modifier.fillMaxWidth(),
        )
        if (targets.size > 1) DestinationChips(targets, target.id) { targetId = it }
        Button(
            onClick = {
                saving = true
                // A failed note stays in the recent list, so the box can be emptied either way.
                onSave(text, target) {
                    saving = false
                    text = ""
                }
            },
            enabled = text.isNotBlank() && !saving,
            modifier = Modifier.padding(top = 4.dp),
        ) { Text(stringResource(R.string.svc_save_note)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DestinationChips(targets: List<CaptureTargetConfig>, selectedId: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        targets.forEach { target ->
            FilterChip(
                selected = target.id == selectedId,
                onClick = { onSelect(target.id) },
                label = { Text(target.name) },
            )
        }
    }
}

/** "Vault/Diary · 2026-12-20.md": the folder and the file a note saved now would go to. */
@Composable
internal fun destinationSummary(target: CaptureTargetConfig): String {
    val path = remember(target.fileNameTemplate) { NoteFormat.filePath(target.fileNameTemplate, LocalDateTime.now()) }
    val place = folderLabel(target.treeUri) + " · " + path
    return if (target.trigger.isBlank()) place else "${target.trigger}  →  $place"
}

@Composable
internal fun folderLabel(treeUri: String?): String = when {
    treeUri == null -> stringResource(R.string.ui_stored_in_app)
    else -> remember(treeUri) { localFolderName(treeUri) } ?: stringResource(R.string.qn_linked_folder)
}

@Composable
private fun noteDetail(note: SavedNote): String = relativeTime(note.savedAt) + " · " + note.targetName

private fun relativeTime(millis: Long): String =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
private fun NoteDialog(
    note: SavedNote,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onUndo: () -> Unit,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
) {
    val failed = note.error != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (failed) stringResource(R.string.qn_not_saved) else note.path) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                note.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 12.dp))
                }
                SelectionContainer { Text(note.text) }
            }
        },
        confirmButton = {
            TextButton(onClick = if (failed) onRetry else onOpen) {
                Text(stringResource(if (failed) R.string.qn_retry else R.string.qn_open_file))
            }
        },
        dismissButton = {
            TextButton(onClick = if (failed) onDiscard else onUndo) {
                Text(
                    stringResource(if (failed) R.string.ui_discard else R.string.qn_remove_from_file),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
    )
}

/** Notes kept inside Expanda are invisible to other apps, so they can be read, shared and copied out here. */
@Composable
private fun InternalNoteDialog(file: File, path: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    val content by produceState<String?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { file.readText() }.getOrDefault("") }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                }.isSuccess
            }
            if (saved) onDismiss() else failed = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(path) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (failed) Text(stringResource(R.string.qn_export_failed), color = MaterialTheme.colorScheme.error)
                SelectionContainer {
                    Text(content.orEmpty(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { exporter.launch(file.name) }) { Text(stringResource(R.string.qn_save_copy)) }
        },
        dismissButton = {
            val text = content
            if (text != null && text.length <= MAX_SHARED_TEXT) {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    runCatching { context.startActivity(Intent.createChooser(send, null)) }
                }) { Text(stringResource(R.string.qn_share)) }
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
    )
}
