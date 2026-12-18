package dev.diego.expanda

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
import androidx.compose.ui.Modifier
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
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
import dev.diego.expanda.ui.AccessibilitySetupHelpDialog
import dev.diego.expanda.ui.ImportKind
import dev.diego.expanda.ui.MainViewModel
import dev.diego.expanda.ui.PreparedImport
import dev.diego.expanda.ui.theme.ExpandaTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private enum class ExportKind { BACKUP, CSV, ESPANSO }

    private val viewModel: MainViewModel by viewModels()
    private val openNewSnippetRequest = mutableStateOf(false)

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
                        if (exportIssues == 0) "Exported successfully"
                        else "Exported with $exportIssues compatibility warnings",
                    )
                }
                    .onFailure { snackbar.showSnackbar("Export failed: ${it.message}") }
            }
        }
        val importLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) scope.launch {
                runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val sourceName = contentResolver.query(
                            uri,
                            arrayOf(OpenableColumns.DISPLAY_NAME),
                            null,
                            null,
                            null,
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        } ?: "import.yml"
                        val bytes = contentResolver.openInputStream(uri)?.use { stream ->
                            val buffer = ByteArray(8192)
                            val out = java.io.ByteArrayOutputStream()
                            while (true) {
                                val n = stream.read(buffer)
                                if (n <= 0) break
                                out.write(buffer, 0, n)
                                require(out.size() <= 16 * 1024 * 1024) { "File exceeds 16 MB import limit" }
                            }
                            out.toByteArray()
                        } ?: throw IllegalStateException("Could not open selected file")
                        viewModel.prepareImportBytes(bytes, sourceName).getOrThrow()
                    }
                }
                    .onSuccess { pendingImport = it }
                    .onFailure { snackbar.showSnackbar("Import failed: ${it.message}") }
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
                    snackbar.showSnackbar("Expanda needs lasting read and write access to this folder.")
                    return@launch
                }
                viewModel.prepareEspansoFolder(uri)
                    .onSuccess { pendingImport = it }
                    .onFailure { snackbar.showSnackbar("Folder scan failed: ${it.message}") }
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
                        title = { Text("Export Espanso source") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Choose an exact source file. Combined export is portable but cannot preserve comments from several files.")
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
                                ) { Text("Combined file") }
                            }
                        },
                        confirmButton = {},
                        dismissButton = {
                            TextButton(onClick = { chooseEspansoExport = false }) { Text("Cancel") }
                        },
                    )
                }
                pendingImport?.let { prepared ->
                    val conflictReport = remember(prepared) { viewModel.analyzeConflicts(prepared) }
                    var conflictStrategy by remember(prepared) {
                        mutableStateOf(ImportConflictStrategy.OVERWRITE_EXISTING)
                    }
                    ImportPreviewDialog(
                        prepared = prepared,
                        conflictReport = conflictReport,
                        strategy = conflictStrategy,
                        onStrategyChange = { conflictStrategy = it },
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
                                                onSuccess = { "Imported ${it.imported} matches" },
                                                onFailure = { "Import failed: ${it.message}" },
                                            ),
                                            actionLabel = if (result.isSuccess && viewModel.canUndoLastImport.value) "Undo" else null,
                                            duration = SnackbarDuration.Long,
                                        )
                                        if (action == SnackbarResult.ActionPerformed) {
                                            viewModel.undoLastImport { undoRes ->
                                                scope.launch {
                                                    snackbar.showSnackbar(
                                                        undoRes.fold(
                                                            onSuccess = { "Undid import ($it matches restored)" },
                                                            onFailure = { "Undo failed: ${it.message}" },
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
                            viewModel.applyImport(prepared, conflictStrategy) { result ->
                                scope.launch {
                                    val msg = result.fold(
                                        onSuccess = {
                                            val verb = if (prepared.replacesExistingData) "Restored" else "Imported"
                                            "$verb ${it.imported} matches" +
                                                if (it.issues.isEmpty()) "" else
                                                    " with ${it.issues.size} warnings: ${it.issues.first().message}"
                                        },
                                        onFailure = { "Import failed: ${it.message}" },
                                    )
                                    val showUndo = result.isSuccess &&
                                        prepared.kind != ImportKind.ESPANSO_FOLDER &&
                                        viewModel.canUndoLastImport.value
                                    val action = snackbar.showSnackbar(
                                        message = msg,
                                        actionLabel = if (showUndo) "Undo" else null,
                                        duration = SnackbarDuration.Long,
                                    )
                                    if (action == SnackbarResult.ActionPerformed) {
                                        viewModel.undoLastImport { undoRes ->
                                            scope.launch {
                                                snackbar.showSnackbar(
                                                    undoRes.fold(
                                                        onSuccess = { "Undid import ($it matches restored)" },
                                                        onFailure = { "Undo failed: ${it.message}" },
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

    @Composable
    private fun ImportPreviewDialog(
        prepared: PreparedImport,
        conflictReport: ImportConflictReport,
        strategy: ImportConflictStrategy,
        onStrategyChange: (ImportConflictStrategy) -> Unit,
        onDismiss: () -> Unit,
        onImportSnippetsOnly: (() -> Unit)?,
        onConfirm: () -> Unit,
    ) {
        val allWarnings = (prepared.issues + conflictReport.compatibilityIssues).distinctBy { it.message }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(prepared.kind.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${prepared.matches.size} matches found")
                    if (prepared.globalVariables.isNotEmpty()) {
                        Text("${prepared.globalVariables.size} global variables")
                    }
                    when {
                        prepared.kind == ImportKind.ESPANSO_FOLDER && prepared.sourceFiles.isEmpty() -> {
                            Text("No YAML files were found. This folder will become the source; existing Expanda YAML will be copied into it.")
                        }
                        prepared.kind == ImportKind.ESPANSO_FOLDER -> {
                            Text("${prepared.sourceFiles.size} source files found. Expanda will read and edit them in this folder.")
                        }
                        prepared.replacesExistingData -> {
                            Text("This restores snippets, settings, exclusions and actions. Current restorable data will be replaced (an undo snapshot is saved automatically).")
                        }
                        else -> {
                            Text(
                                "${conflictReport.newCount} new · ${conflictReport.conflicting.size} trigger conflicts",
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
                                        "…and ${conflictReport.conflicting.size - 4} more conflicts",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("When triggers collide:", style = MaterialTheme.typography.labelMedium)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(
                                            selected = strategy == ImportConflictStrategy.OVERWRITE_EXISTING,
                                            onClick = { onStrategyChange(ImportConflictStrategy.OVERWRITE_EXISTING) },
                                            label = { Text("Overwrite") },
                                        )
                                        FilterChip(
                                            selected = strategy == ImportConflictStrategy.SKIP_EXISTING,
                                            onClick = { onStrategyChange(ImportConflictStrategy.SKIP_EXISTING) },
                                            label = { Text("Skip") },
                                        )
                                        FilterChip(
                                            selected = strategy == ImportConflictStrategy.KEEP_BOTH,
                                            onClick = { onStrategyChange(ImportConflictStrategy.KEEP_BOTH) },
                                            label = { Text("Keep both") },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (allWarnings.isNotEmpty()) {
                        Text(
                            "${allWarnings.size} compatibility warning(s):",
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
                            prepared.replacesExistingData -> "Restore"
                            prepared.kind == ImportKind.ESPANSO_FOLDER -> "Link folder"
                            else -> "Import"
                        },
                    )
                }
            },
            dismissButton = {
                Row {
                    if (onImportSnippetsOnly != null) {
                        TextButton(onClick = onImportSnippetsOnly) { Text("Snippets only") }
                    }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            },
        )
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
        val directRequest = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri)
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        runCatching { startActivity(directRequest) }
            .recoverCatching { startActivity(fallback) }
            .onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)) }
    }
}
