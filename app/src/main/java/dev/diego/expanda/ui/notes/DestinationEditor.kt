package dev.diego.expanda.ui.notes

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.diego.expanda.R
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.CommandTriggerRules
import dev.diego.expanda.plugin.NoteFormat
import dev.diego.expanda.plugin.NotePlacement
import dev.diego.expanda.ui.components.ConfirmationDialog
import java.time.LocalDateTime
import java.util.UUID

internal const val NEW_DESTINATION = "new"

/** Creates or edits one destination. [onSave] gets the whole list, ready to store. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DestinationEditor(
    initial: CaptureTargetConfig?,
    targets: List<CaptureTargetConfig>,
    /** Triggers used by snippets, actions and the palettes. */
    reservedTriggers: Collection<String>,
    onDismiss: () -> Unit,
    onSave: (List<CaptureTargetConfig>) -> Unit,
) {
    val context = LocalContext.current
    val start = remember { initial ?: CaptureTargetConfig(id = "note-" + UUID.randomUUID().toString().take(8), name = "") }
    val id = rememberSaveable { start.id }
    var name by rememberSaveable { mutableStateOf(start.name) }
    var treeUri by rememberSaveable { mutableStateOf(start.treeUri) }
    var fileName by rememberSaveable { mutableStateOf(start.fileNameTemplate) }
    var format by rememberSaveable { mutableStateOf(start.format) }
    var placement by rememberSaveable { mutableStateOf(start.placement) }
    var heading by rememberSaveable { mutableStateOf(start.heading) }
    var trigger by rememberSaveable { mutableStateOf(start.trigger) }
    var permissionFailed by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    val edited = CaptureTargetConfig(
        id = id,
        name = name.trim(),
        treeUri = treeUri,
        fileNameTemplate = fileName.trim(),
        format = format,
        placement = placement,
        heading = heading.trim(),
        trigger = trigger.trim(),
    )
    val fileValid = fileName.isNotBlank() && NoteFormat.isValid(fileName) && "{text}" !in fileName
    val formatValid = NoteFormat.hasText(format) && NoteFormat.isValid(format)
    val headingValid = placement != NotePlacement.HEADING || heading.trim().trimStart('#').isNotBlank()
    val triggerProblem = CommandTriggerRules.check(
        trigger,
        other = "",
        actionShortcuts = reservedTriggers + targets.filter { it.id != id }.map { it.trigger }.filter(String::isNotBlank),
    )
    val canSave = name.isNotBlank() && fileValid && formatValid && headingValid && triggerProblem == null
    val changed = edited != start.copy(name = start.name.trim())

    fun close() {
        if (changed) confirmDiscard = true else onDismiss()
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            permissionFailed = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }.isFailure
            if (!permissionFailed) treeUri = uri.toString()
        }
    }

    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(stringResource(if (initial == null) R.string.qn_new_destination else R.string.qn_edit_destination))
                    },
                    navigationIcon = {
                        IconButton(onClick = ::close) { Icon(Icons.Default.Close, stringResource(R.string.ui_close)) }
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                onSave(if (initial == null) targets + edited else targets.map { if (it.id == id) edited else it })
                            },
                            enabled = canSave,
                        ) { Text(stringResource(R.string.ui_save)) }
                    },
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.qn_name)) },
                    placeholder = { Text(stringResource(R.string.qn_name_example)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Title(R.string.qn_folder)
                Text(folderLabel(treeUri))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { folderPicker.launch(treeUri?.let(Uri::parse)) }) {
                        Text(stringResource(if (treeUri == null) R.string.qn_choose_folder else R.string.qn_change_folder))
                    }
                    if (treeUri != null) {
                        TextButton(onClick = { treeUri = null }) { Text(stringResource(R.string.qn_keep_inside)) }
                    }
                }
                if (permissionFailed) ErrorText(R.string.ui_folder_permission)

                Title(R.string.qn_file)
                Presets(
                    options = listOf(
                        R.string.qn_file_daily to "{date}.md",
                        R.string.qn_file_monthly to "{year}-{month}.md",
                        R.string.qn_file_single to (name.trim().ifBlank { "Inbox" }.replace('/', '-') + ".md"),
                        R.string.qn_file_each to "{date} {time:HH-mm-ss}.md",
                    ),
                    selected = fileName,
                    onSelect = { fileName = it },
                )
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text(stringResource(R.string.qn_file_name)) },
                    singleLine = true,
                    isError = !fileValid,
                    supportingText = {
                        Text(
                            if (fileValid) {
                                stringResource(R.string.qn_file_now, NoteFormat.filePath(fileName, LocalDateTime.now()))
                            } else {
                                stringResource(R.string.qn_template_invalid)
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Title(R.string.qn_format)
                Presets(
                    options = listOf(
                        R.string.qn_format_timed to NoteFormat.TIMED_LIST,
                        R.string.qn_format_list to NoteFormat.LIST,
                        R.string.qn_format_task to NoteFormat.TASK,
                        R.string.qn_format_paragraph to NoteFormat.PARAGRAPH,
                    ),
                    selected = format,
                    onSelect = { format = it },
                )
                OutlinedTextField(
                    value = format,
                    onValueChange = { format = it },
                    label = { Text(stringResource(R.string.qn_template)) },
                    maxLines = 6,
                    isError = !formatValid,
                    supportingText = {
                        Text(
                            stringResource(
                                when {
                                    !NoteFormat.hasText(format) -> R.string.qn_template_needs_text
                                    !formatValid -> R.string.qn_template_invalid
                                    else -> R.string.qn_template_help
                                },
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Title(R.string.qn_position)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        NotePlacement.END to R.string.qn_position_end,
                        NotePlacement.START to R.string.qn_position_start,
                        NotePlacement.HEADING to R.string.qn_position_heading,
                    ).forEach { (value, label) ->
                        FilterChip(selected = placement == value, onClick = { placement = value }, label = { Text(stringResource(label)) })
                    }
                }
                if (placement == NotePlacement.HEADING) {
                    OutlinedTextField(
                        value = heading,
                        onValueChange = { heading = it },
                        label = { Text(stringResource(R.string.qn_heading)) },
                        placeholder = { Text(stringResource(R.string.qn_heading_example)) },
                        supportingText = { Text(stringResource(R.string.qn_heading_help)) },
                        singleLine = true,
                        isError = !headingValid,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Title(R.string.qn_trigger)
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text(stringResource(R.string.qn_trigger_label)) },
                    placeholder = { Text(";n") },
                    singleLine = true,
                    isError = triggerProblem != null,
                    supportingText = {
                        Text(
                            when (triggerProblem) {
                                null -> stringResource(R.string.qn_trigger_help)
                                CommandTriggerRules.Problem.TOO_SHORT -> stringResource(R.string.plg_trigger_err_short)
                                CommandTriggerRules.Problem.TOO_LONG ->
                                    stringResource(R.string.plg_trigger_err_long, CommandTriggerRules.MAX_LENGTH)
                                CommandTriggerRules.Problem.HAS_SPACE -> stringResource(R.string.plg_trigger_err_space)
                                else -> stringResource(R.string.qn_trigger_taken)
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Title(R.string.qn_preview)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    val note = NoteFormat.render(format, stringResource(R.string.qn_preview_note), LocalDateTime.now())
                    Text(
                        NoteFormat.insert("", note, placement, heading).trimEnd(),
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                if (initial != null && targets.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (targets.first().id != id) {
                            OutlinedButton(
                                onClick = { onSave(listOf(edited) + targets.filterNot { it.id == id }) },
                                enabled = canSave,
                            ) { Text(stringResource(R.string.qn_make_main)) }
                        }
                        TextButton(onClick = { confirmDelete = true }) {
                            Text(stringResource(R.string.qn_delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (confirmDiscard) ConfirmationDialog(
        title = stringResource(R.string.editor_discard_title),
        text = stringResource(R.string.editor_discard_body),
        confirmLabel = stringResource(R.string.editor_discard),
        destructive = true,
        onDismiss = { confirmDiscard = false },
        onConfirm = onDismiss,
    )
    if (confirmDelete) ConfirmationDialog(
        title = stringResource(R.string.qn_delete_title, start.name),
        text = stringResource(R.string.qn_delete_body),
        confirmLabel = stringResource(R.string.ui_action_delete),
        destructive = true,
        onDismiss = { confirmDelete = false },
        onConfirm = { onSave(targets.filterNot { it.id == id }) },
    )
}

@Composable
private fun Title(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun ErrorText(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Presets(options: List<Pair<Int, String>>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) ->
            FilterChip(selected = selected == value, onClick = { onSelect(value) }, label = { Text(stringResource(label)) })
        }
    }
}
