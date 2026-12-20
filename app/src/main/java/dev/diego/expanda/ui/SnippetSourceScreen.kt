package dev.diego.expanda.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.EspansoFolderAccess
import dev.diego.expanda.data.EspansoSourceFile
import dev.diego.expanda.data.EspansoSourceText
import dev.diego.expanda.data.EspansoYamlCodec
import kotlinx.coroutines.delay

private data class SourceStatus(val text: String, val error: Boolean = false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SnippetSourceScreen(
    files: List<EspansoSourceFile>,
    linkedFolderUri: String?,
    initialPath: String? = null,
    initialMatchIndex: Int? = null,
    onDismiss: () -> Unit,
    onApply: (EspansoSourceFile, (Result<Int>) -> Unit) -> Unit,
    onChooseFolder: () -> Unit,
    onSyncFolder: ((Result<Int>) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val sourceFocusRequester = remember { FocusRequester() }
    // Not keyed on [files]: saving or syncing replaces the list and must not change the open file.
    var selectedPath by remember(initialPath) { mutableStateOf(initialPath) }
    val selected = files.firstOrNull { it.relativePath == selectedPath } ?: files.firstOrNull()
    var draft by remember(selected?.relativePath) { mutableStateOf(TextFieldValue(selected?.content.orEmpty())) }
    var savedSource by remember(selected?.relativePath) { mutableStateOf(selected?.content.orEmpty()) }
    var status by remember { mutableStateOf<SourceStatus?>(null) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showGuide by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var highlightedRange by remember(initialPath, initialMatchIndex) { mutableStateOf<TextRange?>(null) }
    var initialTargetShown by remember(initialPath, initialMatchIndex) { mutableStateOf(false) }
    val changed = draft.text != savedSource
    val busy = saving || syncing
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    LaunchedEffect(files) {
        if (files.isNotEmpty() && files.none { it.relativePath == selectedPath }) {
            selectedPath = files.first().relativePath
        }
    }

    // Load new content after a sync or an outside edit, but keep the caret when it is what was just saved.
    LaunchedEffect(selected?.relativePath, selected?.content) {
        val content = selected?.content.orEmpty()
        if (draft.text != content) draft = TextFieldValue(content)
        savedSource = content
    }

    LaunchedEffect(selected?.relativePath, initialPath, initialMatchIndex) {
        if (
            !initialTargetShown &&
            selected != null &&
            selected.relativePath == initialPath &&
            initialMatchIndex != null
        ) {
            val span = EspansoSourceText.matchSpans(draft.text).getOrNull(initialMatchIndex)
            if (span != null) {
                initialTargetShown = true
                val target = TextRange(span.start, span.endExclusive)
                highlightedRange = target
                draft = draft.copy(selection = TextRange(span.start.coerceIn(0, draft.text.length)))
                delay(80)
                sourceFocusRequester.requestFocus()
                delay(80)
                keyboardController?.hide()
                delay(4_000)
                if (highlightedRange == target) highlightedRange = null
            }
        }
    }

    fun openFile(path: String) {
        selectedPath = path
        highlightedRange = null
    }

    fun showYamlError(error: Throwable) {
        val problem = EspansoYamlCodec.syntaxProblem(error)
        if (problem == null) {
            status = SourceStatus(error.message ?: resources.getString(R.string.ui_source_invalid_yaml), error = true)
            return
        }
        status = SourceStatus(
            resources.getString(R.string.ui_source_invalid_yaml_line, problem.line, problem.message),
            error = true,
        )
        val range = EspansoSourceText.lineRange(draft.text, problem.line)
        highlightedRange = TextRange(range.start, range.endExclusive)
        draft = draft.copy(selection = TextRange(range.start))
        sourceFocusRequester.requestFocus()
    }

    fun save(onSaved: () -> Unit = {}) {
        val file = selected?.copy(content = draft.text) ?: return
        if (busy) return
        val count = runCatching {
            EspansoYamlCodec.decode(file.content.removePrefix("\uFEFF"), file.relativePath).matches.size
        }.getOrElse { error ->
            showYamlError(error)
            return
        }
        saving = true
        onApply(file) { result ->
            saving = false
            result.onSuccess {
                savedSource = file.content
                highlightedRange = null
                status = SourceStatus(resources.getString(R.string.ui_source_saved, count))
                onSaved()
            }.onFailure {
                status = SourceStatus(it.message ?: resources.getString(R.string.ui_source_save_failed), error = true)
            }
        }
    }

    /** Runs [action] now, or asks what to do with the unsaved changes first. */
    fun afterSaving(action: () -> Unit) {
        if (busy) return
        if (changed) pendingAction = action else action()
    }

    fun copy(label: String, text: String) {
        runCatching {
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText(label, text))
        }.onSuccess { status = SourceStatus(resources.getString(R.string.ui_source_copied, label)) }
            .onFailure { status = SourceStatus(resources.getString(R.string.ui_source_copy_failed, it.message.orEmpty()), error = true) }
    }

    fun openExternal() {
        val tree = linkedFolderUri?.let(Uri::parse) ?: return
        val file = selected ?: return
        val uri = runCatching { EspansoFolderAccess.findFileUri(context, tree, file.relativePath) }.getOrNull()
        if (uri == null) {
            status = SourceStatus(resources.getString(R.string.ui_source_sync_first), error = true)
            return
        }
        val intent = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(uri, "text/yaml")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, resources.getString(R.string.ui_source_open_with))
        runCatching { context.startActivity(chooser) }
            .onFailure { status = SourceStatus(resources.getString(R.string.ui_source_no_editor), error = true) }
    }

    fun syncFolder() {
        if (linkedFolderUri == null || busy) return
        syncing = true
        status = SourceStatus(resources.getString(R.string.ui_syncing))
        onSyncFolder { result ->
            syncing = false
            status = result.fold(
                onSuccess = { count -> SourceStatus(resources.getString(R.string.ui_source_synced, count)) },
                onFailure = { error -> SourceStatus(resources.getString(R.string.ui_sync_failed, error.message ?: resources.getString(R.string.ui_error_unknown)), error = true) },
            )
        }
    }

    // A slow sync must not trap the user here; there is nothing unsaved while it runs.
    fun leave() {
        if (syncing) onDismiss() else afterSaving(onDismiss)
    }

    BackHandler(onBack = ::leave)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.ui_source_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = ::leave) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    TextButton(onClick = { save() }, enabled = changed && !busy && selected != null) {
                        Text(stringResource(R.string.ui_save), fontWeight = FontWeight.SemiBold)
                    }
                    SourceMenu(
                        linked = linkedFolderUri != null,
                        hasFile = selected != null,
                        onCopy = { copy(selected?.relativePath.orEmpty(), draft.text) },
                        onOpenExternal = { afterSaving(::openExternal) },
                        onChangeFolder = { afterSaving(onChooseFolder) },
                        onGuide = { showGuide = true },
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SourceFolderRow(
                linkedFolderUri = linkedFolderUri,
                busy = busy,
                onChooseFolder = { afterSaving(onChooseFolder) },
                onSyncFolder = { afterSaving(::syncFolder) },
            )
            if (selected == null) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(
                            if (linkedFolderUri == null) R.string.ui_source_empty_none else R.string.ui_source_empty_folder,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                SourceFileTabs(
                    files = files,
                    openPath = selected.relativePath,
                    changed = changed,
                    onOpen = { path ->
                        afterSaving {
                            status = null
                            openFile(path)
                        }
                    },
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        if (it.text.length <= 2_000_000) {
                            if (it.text != draft.text) {
                                highlightedRange = null
                                status = null
                            }
                            draft = it
                        }
                    },
                    readOnly = busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .focusRequester(sourceFocusRequester)
                        .semantics { contentDescription = selected.relativePath },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    visualTransformation = VisualTransformation { original ->
                        val transformed = buildAnnotatedString {
                            append(original)
                            highlightedRange?.let { range ->
                                val start = range.start.coerceIn(0, original.length)
                                val end = range.end.coerceIn(start, original.length)
                                if (end > start) {
                                    addStyle(
                                        SpanStyle(background = Color(0xFFFFE082).copy(alpha = 0.62f)),
                                        start,
                                        end,
                                    )
                                }
                            }
                        }
                        TransformedText(transformed, OffsetMapping.Identity)
                    },
                )
            }
            if (!imeVisible || status?.error == true) {
                status?.let { current ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(max = 160.dp),
                        color = if (current.error) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (current.error) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            current.text,
                            modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }

    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(stringResource(R.string.ui_save_file_title, selected?.relativePath.orEmpty())) },
            text = { Text(stringResource(R.string.ui_source_unsaved_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingAction = null
                        save(onSaved = action)
                    },
                ) { Text(stringResource(R.string.ui_save)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text(stringResource(R.string.action_cancel)) }
                TextButton(
                    onClick = {
                        pendingAction = null
                        draft = TextFieldValue(savedSource)
                        highlightedRange = null
                        status = null
                        action()
                    },
                ) { Text(stringResource(R.string.ui_discard)) }
            },
        )
    }

    if (showGuide) {
        SourceGuideDialog(
            onDismiss = { showGuide = false },
            onCopyPrompt = {
                copy(resources.getString(R.string.ui_source_ai_prompt_label), espansoAiPrompt(selected?.relativePath.orEmpty(), draft.text))
                showGuide = false
            },
        )
    }
}

@Composable
private fun SourceMenu(
    linked: Boolean,
    hasFile: Boolean,
    onCopy: () -> Unit,
    onOpenExternal: () -> Unit,
    onChangeFolder: () -> Unit,
    onGuide: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }

    @Composable
    fun Entry(label: Int, enabled: Boolean = true, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(label)) },
        enabled = enabled,
        onClick = {
            open = false
            onClick()
        },
    )

    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, stringResource(R.string.snp_more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Entry(R.string.ui_source_copy_all, enabled = hasFile, onClick = onCopy)
            if (linked) {
                Entry(R.string.ui_source_open_external, enabled = hasFile, onClick = onOpenExternal)
                Entry(R.string.ui_change_folder_title, onClick = onChangeFolder)
            }
            Entry(R.string.ui_guide_title, onClick = onGuide)
        }
    }
}

/** One chip per file. The open one is filled, and shows a dot while it has unsaved changes. */
@Composable
private fun SourceFileTabs(
    files: List<EspansoSourceFile>,
    openPath: String,
    changed: Boolean,
    onOpen: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(openPath) {
        val index = files.indexOfFirst { it.relativePath == openPath }
        if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            listState.scrollToItem(index)
        }
    }
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(files, key = EspansoSourceFile::relativePath) { file ->
            val isOpen = file.relativePath == openPath
            FilterChip(
                selected = isOpen,
                onClick = { if (!isOpen) onOpen(file.relativePath) },
                label = { Text(if (isOpen && changed) "${file.relativePath} •" else file.relativePath) },
                leadingIcon = if (isOpen) {
                    { Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

/** Where the files live, in one line: the linked folder (tap to change it) and its sync button, or a way to link one. */
@Composable
private fun SourceFolderRow(
    linkedFolderUri: String?,
    busy: Boolean,
    onChooseFolder: () -> Unit,
    onSyncFolder: () -> Unit,
) {
    val linked = linkedFolderUri != null
    val folderName = remember(linkedFolderUri) { linkedFolderUri?.let(::localFolderName) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.small)
                .clickable(
                    enabled = !busy,
                    onClickLabel = stringResource(
                        if (linked) R.string.ui_change_folder_title else R.string.ui_link_folder_action,
                    ),
                    role = Role.Button,
                    onClick = onChooseFolder,
                ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (linked) Icons.Default.Folder else Icons.Default.PhoneAndroid,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                folderName ?: stringResource(if (linked) R.string.ui_folder_linked_title else R.string.ui_stored_in_app),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (linked) {
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (linked) {
            IconButton(onClick = onSyncFolder, enabled = !busy) {
                Icon(Icons.Default.Sync, stringResource(R.string.ui_sync_folder))
            }
        } else {
            TextButton(onClick = onChooseFolder, enabled = !busy) {
                Text(stringResource(R.string.ui_link_folder_action))
            }
        }
    }
}

/** Only device storage has readable ids (`primary:Documents/espanso`); other providers use opaque ones. */
internal fun localFolderName(treeUri: String): String? = runCatching {
    val uri = Uri.parse(treeUri)
    if (uri.authority != "com.android.externalstorage.documents") return null
    DocumentsContract.getTreeDocumentId(uri).substringAfter(':').takeIf(String::isNotBlank)
}.getOrNull()

@Composable
private fun SourceGuideDialog(onDismiss: () -> Unit, onCopyPrompt: () -> Unit) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AutoAwesome, null) },
        title = { Text(resources.getString(R.string.ui_guide_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GuideBlock(resources.getString(R.string.ui_guide_plain_title), resources.getString(R.string.ui_guide_plain_body))
                GuideBlock(resources.getString(R.string.ui_guide_format_title), resources.getString(R.string.ui_guide_format_body))
                GuideBlock(resources.getString(R.string.ui_guide_safe_title), resources.getString(R.string.ui_guide_safe_body))
                GuideBlock(resources.getString(R.string.ui_guide_sync_title), resources.getString(R.string.ui_guide_sync_body))
                GuideBlock(resources.getString(R.string.ui_guide_docs_title), resources.getString(R.string.ui_guide_docs_body))
            }
        },
        confirmButton = {
            Button(onClick = onCopyPrompt) {
                Icon(Icons.Default.AutoAwesome, null)
                Text(" " + resources.getString(R.string.ui_source_copy_prompt))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(resources.getString(R.string.ui_close)) } },
    )
}

@Composable
private fun GuideBlock(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

private fun espansoAiPrompt(path: String, source: String): String = """
    Edit the Espanso match-set file "$path" using standard Espanso YAML syntax.
    Follow https://espanso.org/docs/matches/basics/ and the related official pages for variables, forms and regex triggers.
    Preserve comments, ordering, quoting, multiline scalar style and every unrelated match.
    Return only the complete YAML file, without Markdown fences or explanation.

    Requested change:
    [DESCRIBE THE CHANGE HERE]

    Current file:
    $source
""".trimIndent()
