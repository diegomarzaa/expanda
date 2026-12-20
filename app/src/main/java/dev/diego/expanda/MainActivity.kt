package dev.diego.expanda

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.diego.expanda.data.ImportConflictReport
import dev.diego.expanda.data.ImportConflictStrategy
import dev.diego.expanda.service.SideloadAccess
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.diego.expanda.data.EspansoSourceFile
import dev.diego.expanda.service.AccessibilityStatus
import dev.diego.expanda.ui.ExpandaApp
import androidx.compose.ui.res.stringResource
import dev.diego.expanda.ui.onboarding.AccessibilitySetupHelpDialog
import dev.diego.expanda.ui.settings.AppLocale
import dev.diego.expanda.ui.ImportKind
import dev.diego.expanda.ui.MainViewModel
import dev.diego.expanda.ui.PreparedImport
import dev.diego.expanda.ui.theme.ExpandaTheme
import dev.diego.expanda.R
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private enum class ExportKind { BACKUP, CSV, ESPANSO }

    private val viewModel: MainViewModel by viewModels()
    private val openNewSnippetRequest = mutableStateOf(false)

    // API 26-32 apply the per-app language here; API 33+ uses LocaleManager instead.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep the app window anchored when the IME opens. Without an explicit
        // resize policy Android may pan the whole activity to reveal the focused
        // field, which also drags Scaffold bottom bars far above the keyboard.
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        openNewSnippetRequest.value = intent.getBooleanExtra(dev.diego.expanda.service.ExpansionAccessibilityService.EXTRA_OPEN_NEW_SNIPPET, false)
        setContent { ExpandaRoot(viewModel) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(dev.diego.expanda.service.ExpansionAccessibilityService.EXTRA_OPEN_NEW_SNIPPET, false)) {
            openNewSnippetRequest.value = true
        }
    }

    @Composable
    private fun ExpandaRoot(viewModel: MainViewModel) {
        val state by viewModel.uiState.collectAsState()
        val espansoSourceFiles by viewModel.sourceFiles.collectAsState()
        val scope = rememberCoroutineScope()
        val snackbar = remember { SnackbarHostState() }
        var serviceEnabled = remember { androidx.compose.runtime.mutableStateOf(AccessibilityStatus.isEnabled(this)) }
        var backgroundAllowed by remember { mutableStateOf(isBackgroundOperationAllowed()) }
        val needsRestrictedSettings = SideloadAccess.needsRestrictedSettingsGuidance(
            this,
            serviceEnabled.value,
            state.settings.restrictedSettingsHintDismissed,
        )
        var accessibilitySetupPending by remember { mutableStateOf(false) }
        var showAccessibilitySetupHelp by remember { mutableStateOf(false) }
        var exportKind by remember { mutableStateOf(ExportKind.BACKUP) }
        var exactEspansoExport by remember { mutableStateOf<EspansoSourceFile?>(null) }
        var chooseEspansoExport by remember { mutableStateOf(false) }
        var pendingImport by remember { mutableStateOf<PreparedImport?>(null) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            serviceEnabled.value = AccessibilityStatus.isEnabled(this)
            backgroundAllowed = isBackgroundOperationAllowed()
            if (accessibilitySetupPending && !serviceEnabled.value && needsRestrictedSettings) {
                showAccessibilitySetupHelp = true
            }
            accessibilitySetupPending = false
            viewModel.refreshEspansoFolderSilently()
            val app = application as ExpandaApplication
            scope.launch {
                app.settingsRepository.awaitLoaded()
                if (app.settingsRepository.settings.value.clipboardHistoryEnabled) {
                    app.clipboardMonitor.capture()
                }
            }
        }

        val exportLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/plain"),
        ) { uri ->
            if (uri != null) scope.launch {
                var exportIssues = 0
                runCatching {
                    val output = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val content = when (exportKind) {
                            ExportKind.BACKUP -> viewModel.exportBackup()
                            ExportKind.CSV -> viewModel.exportCsv()
                            ExportKind.ESPANSO -> exactEspansoExport?.content ?: viewModel.exportEspanso().also {
                                exportIssues = it.issues.size
                            }.yaml
                        }
                        contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter(Charsets.UTF_8).use {
                            it.write(content)
                        }
                    }
                    output
                }.onSuccess {
                    snackbar.showSnackbar(
                        if (exportIssues == 0) getString(R.string.ui_export_ok)
                        else getString(R.string.ui_export_warnings, exportIssues),
                    )
                }
                    .onFailure { snackbar.showSnackbar(getString(R.string.ui_export_failed, it.message.orEmpty())) }
            }
        }
        val importLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            if (uris.isNotEmpty()) scope.launch {
                runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        // Snippet packs install straight away; every other file joins one review.
                        val prepared = mutableListOf<PreparedImport>()
                        var packSnippets = 0
                        uris.forEach { uri ->
                            val (sourceName, bytes) = readImportFile(uri)
                            if (sourceName.lowercase().endsWith(".zip") && isDeclarativeSnippetPack(bytes)) {
                                packSnippets += viewModel.installSnippetPackZip(bytes)
                            } else if (viewModel.offerActionImport(bytes.toString(Charsets.UTF_8))) {
                                // Shared text actions get their own review in the Actions tab.
                            } else {
                                prepared += viewModel.prepareImportBytes(bytes, sourceName)
                                    .getOrElse { error -> throw IllegalStateException("$sourceName: ${error.message}", error) }
                            }
                        }
                        if (packSnippets > 0) {
                            scope.launch { snackbar.showSnackbar(getString(R.string.ui_imported_snippets, packSnippets)) }
                        }
                        prepared.takeIf { it.isNotEmpty() }?.let(viewModel::combineImports)
                    }
                }
                    .onSuccess { prepared -> if (prepared != null) pendingImport = prepared }
                    .onFailure { snackbar.showSnackbar(getString(R.string.ui_import_failed, it.message.orEmpty())) }
            }
        }
        val folderLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocumentTree(),
        ) { uri ->
            if (uri != null) scope.launch {
                val permission = runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
                if (permission.isFailure) {
                    snackbar.showSnackbar(getString(R.string.ui_folder_permission))
                    return@launch
                }
                viewModel.prepareEspansoFolder(uri)
                    .onSuccess { pendingImport = it }
                    .onFailure { snackbar.showSnackbar(getString(R.string.ui_folder_scan_failed, it.message.orEmpty())) }
            }
        }

        ExpandaTheme(state.settings) {
                ExpandaApp(
                state = state,
                serviceEnabled = serviceEnabled.value,
                backgroundAllowed = backgroundAllowed,
                viewModel = viewModel,
                snackbarHostState = snackbar,
                openNewSnippetRequest = openNewSnippetRequest.value,
                onNewSnippetRequestConsumed = { openNewSnippetRequest.value = false },
                onOpenAccessibilitySettings = {
                    accessibilitySetupPending = true
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                needsRestrictedSettings = needsRestrictedSettings,
                onOpenBackgroundSettings = ::openBackgroundSettings,
                onExportJson = { exportKind = ExportKind.BACKUP; exportLauncher.launch("expanda-backup.json") },
                onExportCsv = { exportKind = ExportKind.CSV; exportLauncher.launch("expanda-matches.csv") },
                onExportEspanso = {
                    exportKind = ExportKind.ESPANSO
                    when (espansoSourceFiles.size) {
                        0 -> {
                            exactEspansoExport = null
                            exportLauncher.launch("expanda.yml")
                        }
                        1 -> {
                            exactEspansoExport = espansoSourceFiles.single()
                            exportLauncher.launch(espansoSourceFiles.single().relativePath.substringAfterLast('/'))
                        }
                        else -> chooseEspansoExport = true
                    }
                },
                // Storage providers disagree on YAML MIME types (and some expose .yml as
                // application/octet-stream). Let the user select the file, then rely on
                // MainViewModel's content-based JSON/YAML/CSV validation.
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onChooseEspansoFolder = { folderLauncher.launch(state.settings.espansoFolderUri?.let(Uri::parse)) },
                )
                if (showAccessibilitySetupHelp) {
                    AccessibilitySetupHelpDialog(
                        onOpenAppInfo = {
                            showAccessibilitySetupHelp = false
                            openAppDetails()
                        },
                        onOpenAccessibility = {
                            showAccessibilitySetupHelp = false
                            accessibilitySetupPending = true
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onCantEnable = {
                            showAccessibilitySetupHelp = false
                            viewModel.dismissRestrictedSettingsHint()
                        },
                        onDismiss = { showAccessibilitySetupHelp = false },
                    )
                }
                if (chooseEspansoExport) {
                    AlertDialog(
                        onDismissRequest = { chooseEspansoExport = false },
                        title = { Text(stringResource(R.string.ui_export_source_title)) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.ui_export_choose_body))
                                espansoSourceFiles.forEach { file ->
                                    TextButton(
                                        onClick = {
                                            chooseEspansoExport = false
                                            exactEspansoExport = file
                                            exportLauncher.launch(file.relativePath.substringAfterLast('/'))
                                        },
                                    ) { Text(file.relativePath) }
                                }
                                TextButton(
                                    onClick = {
                                        chooseEspansoExport = false
                                        exactEspansoExport = null
                                        exportLauncher.launch("expanda-combined.yml")
                                    },
                                ) { Text(stringResource(R.string.ui_export_combined)) }
                            }
                        },
                        confirmButton = {},
                        dismissButton = {
                            TextButton(onClick = { chooseEspansoExport = false }) { Text(stringResource(R.string.action_cancel)) }
                        },
                    )
                }
                pendingImport?.let { prepared ->
                    val conflictReport = remember(prepared) { viewModel.analyzeConflicts(prepared) }
                    var conflictStrategy by remember(prepared) {
                        mutableStateOf(ImportConflictStrategy.OVERWRITE_EXISTING)
                    }
                    val currentFolder = state.settings.espansoFolderUri
                    // Nothing to decide when the same folder is picked again.
                    val choosesFiles = prepared.kind == ImportKind.ESPANSO_FOLDER &&
                        prepared.linkedFolderUri != currentFolder
                    var bringFiles by remember(prepared) {
                        mutableStateOf(choosesFiles && prepared.sourceFiles.isEmpty())
                    }
                    ImportPreviewDialog(
                        prepared = prepared,
                        conflictReport = conflictReport,
                        strategy = conflictStrategy,
                        onStrategyChange = { conflictStrategy = it },
                        folderChoice = if (choosesFiles) {
                            {
                                FolderFilesChoice(
                                    folderIsEmpty = prepared.sourceFiles.isEmpty(),
                                    changingFolder = currentFolder != null,
                                    losesSnippets = currentFolder == null && state.matches.isNotEmpty(),
                                    bringFiles = bringFiles,
                                    onChange = { bringFiles = it },
                                )
                            }
                        } else null,
                        onDismiss = { pendingImport = null },
                        onImportSnippetsOnly = if (prepared.replacesExistingData) {
                            {
                                pendingImport = null
                                val snippetsOnly = prepared.copy(
                                    kind = ImportKind.SNIPPET_BACKUP,
                                    settings = null,
                                    actions = null,
                                )
                                viewModel.applyImport(snippetsOnly, conflictStrategy) { result ->
                                    scope.launch {
                                        val action = snackbar.showSnackbar(
                                            message = result.fold(
                                                onSuccess = { getString(R.string.ui_imported_snippets, it.imported) },
                                                onFailure = { getString(R.string.ui_import_failed, it.message.orEmpty()) },
                                            ),
                                            actionLabel = if (result.isSuccess && viewModel.canUndoLastImport.value) getString(R.string.ui_undo) else null,
                                            duration = SnackbarDuration.Long,
                                        )
                                        if (action == SnackbarResult.ActionPerformed) {
                                            viewModel.undoLastImport { undoRes ->
                                                scope.launch {
                                                    snackbar.showSnackbar(
                                                        undoRes.fold(
                                                            onSuccess = { getString(R.string.ui_undid, it) },
                                                            onFailure = { getString(R.string.ui_undo_failed, it.message.orEmpty()) },
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else null,
                        onConfirm = {
                            pendingImport = null
                            viewModel.applyImport(prepared.copy(bringFiles = bringFiles), conflictStrategy) { result ->
                                scope.launch {
                                    val msg = result.fold(
                                        onSuccess = {
                                            val base = if (prepared.replacesExistingData) {
                                                getString(R.string.ui_restored_snippets, it.imported)
                                            } else {
                                                getString(R.string.ui_imported_snippets, it.imported)
                                            }
                                            if (it.issues.isEmpty()) base else
                                                base + " " + getString(R.string.ui_import_warnings_inline, it.issues.size, it.issues.first().message)
                                        },
                                        onFailure = { getString(R.string.ui_import_failed, it.message.orEmpty()) },
                                    )
                                    val showUndo = result.isSuccess &&
                                        prepared.kind != ImportKind.ESPANSO_FOLDER &&
                                        viewModel.canUndoLastImport.value
                                    val action = snackbar.showSnackbar(
                                        message = msg,
                                        actionLabel = if (showUndo) getString(R.string.ui_undo) else null,
                                        duration = SnackbarDuration.Long,
                                    )
                                    if (action == SnackbarResult.ActionPerformed) {
                                        viewModel.undoLastImport { undoRes ->
                                            scope.launch {
                                                snackbar.showSnackbar(
                                                    undoRes.fold(
                                                        onSuccess = { getString(R.string.ui_undid, it) },
                                                        onFailure = { getString(R.string.ui_undo_failed, it.message.orEmpty()) },
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
        }
    }

    /** Reads a picked file with a size cap, returning its display name and bytes. */
    private fun readImportFile(uri: android.net.Uri): Pair<String, ByteArray> {
        val sourceName = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: "import.yml"
        val bytes = contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            while (true) {
                val n = stream.read(buffer)
                if (n <= 0) break
                out.write(buffer, 0, n)
                require(out.size() <= 16 * 1024 * 1024) { getString(R.string.ui_file_too_big) }
            }
            out.toByteArray()
        } ?: throw IllegalStateException(getString(R.string.ui_file_open_failed))
        return sourceName to bytes
    }

    @Composable
    private fun ImportPreviewDialog(
        prepared: PreparedImport,
        conflictReport: ImportConflictReport,
        strategy: ImportConflictStrategy,
        onStrategyChange: (ImportConflictStrategy) -> Unit,
        folderChoice: (@Composable () -> Unit)?,
        onDismiss: () -> Unit,
        onImportSnippetsOnly: (() -> Unit)?,
        onConfirm: () -> Unit,
    ) {
        val allWarnings = (prepared.issues + conflictReport.compatibilityIssues).distinctBy { it.message }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    if (prepared.kind == ImportKind.MULTIPLE) {
                        stringResource(R.string.ui_import_several_title, prepared.parts.size)
                    } else {
                        prepared.kind.label
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (prepared.kind != ImportKind.ESPANSO_FOLDER || prepared.sourceFiles.isNotEmpty()) {
                        Text(stringResource(R.string.ui_import_matches_found, prepared.matches.size))
                    }
                    if (prepared.globalVariables.isNotEmpty()) {
                        Text(stringResource(R.string.ui_import_globals, prepared.globalVariables.size))
                    }
                    when {
                        prepared.kind == ImportKind.ESPANSO_FOLDER && prepared.sourceFiles.isEmpty() -> {
                            Text(stringResource(R.string.ui_import_no_yaml))
                        }
                        prepared.kind == ImportKind.ESPANSO_FOLDER -> {
                            Text(stringResource(R.string.ui_import_source_files, prepared.sourceFiles.size))
                        }
                        prepared.replacesExistingData -> {
                            Text(stringResource(R.string.ui_import_restore_body))
                        }
                        else -> {
                            Text(
                                stringResource(R.string.ui_import_conflicts, conflictReport.newCount, conflictReport.conflicting.size),
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (conflictReport.conflicting.isNotEmpty()) {
                                conflictReport.conflicting.take(4).forEach { item ->
                                    Text(
                                        "• ${item.trigger}: \"${item.existingReplacement.take(20)}\" → \"${item.incomingReplacement.take(20)}\"",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (conflictReport.conflicting.size > 4) {
                                    Text(
                                        stringResource(R.string.ui_import_more_conflicts, conflictReport.conflicting.size - 4),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(stringResource(R.string.ui_conflict_title), style = MaterialTheme.typography.labelMedium)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(
                                            selected = strategy == ImportConflictStrategy.OVERWRITE_EXISTING,
                                            onClick = { onStrategyChange(ImportConflictStrategy.OVERWRITE_EXISTING) },
                                            label = { Text(stringResource(R.string.ui_conflict_overwrite)) },
                                        )
                                        FilterChip(
                                            selected = strategy == ImportConflictStrategy.SKIP_EXISTING,
                                            onClick = { onStrategyChange(ImportConflictStrategy.SKIP_EXISTING) },
                                            label = { Text(stringResource(R.string.ui_conflict_skip)) },
                                        )
                                        FilterChip(
                                            selected = strategy == ImportConflictStrategy.KEEP_BOTH,
                                            onClick = { onStrategyChange(ImportConflictStrategy.KEEP_BOTH) },
                                            label = { Text(stringResource(R.string.ui_conflict_keep)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    folderChoice?.invoke()
                    if (allWarnings.isNotEmpty()) {
                        Text(
                            stringResource(R.string.ui_import_warnings_count, allWarnings.size),
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        allWarnings.take(3).forEach { issue ->
                            Text(
                                "• ${issue.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onConfirm) {
                    Text(
                        when {
                            prepared.replacesExistingData -> getString(R.string.ui_restore_action)
                            prepared.kind == ImportKind.ESPANSO_FOLDER -> getString(R.string.ui_link_folder_action)
                            else -> getString(R.string.ui_import_action)
                        },
                    )
                }
            },
            dismissButton = {
                Row {
                    if (onImportSnippetsOnly != null) {
                        TextButton(onClick = onImportSnippetsOnly) { Text(stringResource(R.string.ui_import_snippets_only)) }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                }
            },
        )
    }

    /** What happens to the current files when another folder is linked. */
    @Composable
    private fun FolderFilesChoice(
        folderIsEmpty: Boolean,
        changingFolder: Boolean,
        losesSnippets: Boolean,
        bringFiles: Boolean,
        onChange: (Boolean) -> Unit,
    ) {
        val options = listOf(
            true to R.string.ui_folder_bring_files,
            false to if (folderIsEmpty) R.string.ui_folder_start_fresh else R.string.ui_folder_only_its_files,
        )
        Column {
            options.forEach { (bring, label) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = bringFiles == bring, role = Role.RadioButton) { onChange(bring) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = bringFiles == bring, onClick = null)
                    Text(stringResource(label), Modifier.padding(start = 8.dp))
                }
            }
        }
        if (bringFiles && !folderIsEmpty) {
            Text(stringResource(R.string.ui_folder_bring_clash), style = MaterialTheme.typography.bodySmall)
        }
        if (changingFolder) {
            Text(stringResource(R.string.ui_folder_old_kept), style = MaterialTheme.typography.bodySmall)
        }
        if (!bringFiles && losesSnippets) {
            Text(
                stringResource(R.string.ui_folder_loses_snippets),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    private fun openAppDetails() {
        startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName"),
            ),
        )
    }

    private fun isBackgroundOperationAllowed(): Boolean {
        val powerManager = getSystemService(PowerManager::class.java)
        return powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun openBackgroundSettings() {
        val packageUri = Uri.parse("package:$packageName")
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
        if (!BuildConfig.ALLOW_DIRECT_BATTERY_EXEMPTION) {
            // Store builds only point the user at the system list; they never ask for the exemption.
            runCatching { startActivity(fallback) }.onFailure { startActivity(details) }
            return
        }
        val directRequest = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
        runCatching { startActivity(directRequest) }
            .recoverCatching { startActivity(fallback) }
            .onFailure { startActivity(details) }
    }
}

/** True when [bytes] is a zip that carries a declarative Expanda pack manifest. */
private fun isDeclarativeSnippetPack(bytes: ByteArray): Boolean = runCatching {
    java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
        generateSequence { zip.nextEntry }.any { entry ->
            val name = entry.name.substringAfterLast('/')
            name == dev.diego.expanda.plugin.DeclarativePluginLoader.MANIFEST_FILE
        }
    }
}.getOrDefault(false)
