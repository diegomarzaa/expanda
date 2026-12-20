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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.diego.expanda.R
import dev.diego.expanda.data.ImportConflictStrategy
import dev.diego.expanda.data.packs.SnippetConflictChoice
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.NoteFormat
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
private const val MAX_SHARED_TEXT = 100_000

/** Quick notes settings: snippets that save notes first, then the optional ways, the destinations and what was saved. */
@Composable
internal fun QuickNotesPanel(
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    /** Null while the command palette is off or has no trigger. */
    paletteTrigger: String?,
    reservedTriggers: Collection<String>,
    onOpenPalette: () -> Unit,
    onCreateNoteSnippet: () -> Unit,
) {
    val resources = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val targets by viewModel.captureTargets.collectAsState()
    val recent by viewModel.recentNotes.collectAsState()
    val packs by viewModel.snippetPackCatalog.collectAsState()
    val menus by viewModel.noteMenus.collectAsState()
    // Holds the id being edited, or NEW_DESTINATION.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var showSaved by rememberSaveable { mutableStateOf(false) }
    val internalFiles by produceState(emptyList<File>(), recent) { value = viewModel.internalNoteFiles() }
    val failed = recent.count { it.error != null }

    Column(Modifier.fillMaxWidth()) {
        // The only copy of these notes is in the app, so they cannot stay hidden in the list.
        if (failed > 0) SettingsRow(
            icon = Icons.Default.Warning,
            title = pluralStringResource(R.plurals.qn_failed_count, failed, failed),
            destructive = true,
            onClick = { showSaved = true },
        )

        SettingsSectionTitle(stringResource(R.string.qn_use_snippets))
        SettingsRow(
            icon = Icons.Default.Add,
            title = stringResource(R.string.qn_create_snippet),
            summary = stringResource(R.string.qn_create_snippet_body, stringResource(R.string.editor_hooks_title)),
            onClick = onCreateNoteSnippet,
        )
        packs.entries.firstOrNull { it.pack.id == NOTES_PACK }?.let { entry ->
            SettingsRow(
                icon = Icons.AutoMirrored.Filled.List,
                title = stringResource(R.string.qn_ready_snippets),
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
                            val keepMine = SnippetConflictChoice.entries.first { it.strategy == ImportConflictStrategy.SKIP_EXISTING }
                            viewModel.installSnippetPacks(listOf(entry.pack), keepMine) { result ->
                                val text = resources.getString(if (result.isSuccess) R.string.qn_snippets_added else R.string.snp_pack_failed)
                                scope.launch { snackbarHostState.showSnackbar(text) }
                            }
                        }) { Text(stringResource(R.string.qn_add)) }
                    }
                },
            )
        }

        SettingsSectionTitle(stringResource(R.string.qn_section_other))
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
        if (paletteTrigger != null) {
            SettingsSwitchRow(
                icon = Icons.Default.Keyboard,
                title = stringResource(R.string.qn_use_palette, paletteTrigger),
                summary = stringResource(R.string.qn_use_palette_body),
                checked = menus.palette,
                onCheckedChange = { viewModel.setNoteMenus(menus.copy(palette = it)) },
            )
            if (menus.palette) TextButton(onClick = onOpenPalette, modifier = Modifier.padding(start = 48.dp)) {
                Text(stringResource(R.string.qn_change_palette_trigger))
            }
        }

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
        if (recent.isNotEmpty() || internalFiles.isNotEmpty()) SettingsRow(
            icon = Icons.Default.History,
            title = stringResource(R.string.qn_saved_notes),
            summary = stringResource(R.string.qn_saved_notes_body),
            onClick = { showSaved = true },
        )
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
    if (showSaved) SavedNotesDialog(viewModel, targets, recent, internalFiles, onDismiss = { showSaved = false })
}

/** The latest notes and the files kept inside Expanda, away from the settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedNotesDialog(
    viewModel: MainViewModel,
    targets: List<CaptureTargetConfig>,
    recent: List<SavedNote>,
    internalFiles: List<File>,
    onDismiss: () -> Unit,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    // Its own host: the app's snackbar would be behind this window.
    val messages = remember { SnackbarHostState() }
    var openNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var openFile by remember { mutableStateOf<File?>(null) }

    fun message(text: Int, vararg args: Any) {
        scope.launch { messages.showSnackbar(resources.getString(text, *args)) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.qn_saved_notes)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.ui_close)) }
                    },
                    actions = {
                        if (recent.any { it.error == null }) TextButton(onClick = viewModel::clearRecentNotes) {
                            Text(stringResource(R.string.qn_clear_recent))
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(messages) },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                if (recent.isNotEmpty()) item { SettingsSectionTitle(stringResource(R.string.qn_section_recent)) }
                items(recent.sortedBy { it.error == null }, key = SavedNote::id) { note ->
                    SettingsRow(
                        icon = if (note.error != null) Icons.Default.Warning else Icons.Default.Edit,
                        title = note.text.lineSequence().first().take(80),
                        summary = if (note.error != null) stringResource(R.string.qn_not_saved) else noteDetail(note),
                        destructive = note.error != null,
                        onClick = { openNoteId = note.id },
                    )
                }
                if (internalFiles.isNotEmpty()) item { SettingsSectionTitle(stringResource(R.string.qn_section_files)) }
                items(internalFiles, key = File::getPath) { file ->
                    SettingsRow(
                        icon = Icons.Default.PhoneAndroid,
                        title = viewModel.internalNotePath(file),
                        summary = relativeTime(file.lastModified()),
                        onClick = { openFile = file },
                    )
                }
            }
        }
    }

    recent.firstOrNull { it.id == openNoteId }?.let { note ->
        NoteDialog(
            note = note,
            onDismiss = { openNoteId = null },
            onOpen = {
                val file = viewModel.internalNoteFile(note)
                openNoteId = null
                if (file != null) openFile = file
                else viewModel.openNote(note) { opened -> if (!opened) message(R.string.svc_note_no_app) }
            },
            onUndo = {
                openNoteId = null
                viewModel.undoNote(note) { undone ->
                    message(if (undone.isSuccess) R.string.svc_note_undone else R.string.svc_note_undo_failed)
                }
            },
            onRetry = {
                openNoteId = null
                val target = targets.firstOrNull { it.id == note.targetId } ?: targets.first()
                viewModel.retryNote(note, target) { result ->
                    result.onSuccess { message(R.string.svc_saved_to, it.targetName) }
                        .onFailure { message(R.string.qn_failed_here) }
                }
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
