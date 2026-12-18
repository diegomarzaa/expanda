package dev.diego.expanda.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.SourceWorkspaceState
import dev.diego.expanda.ui.MainUiState
import dev.diego.expanda.ui.MainViewModel
import dev.diego.expanda.ui.components.ConfirmationDialog
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * Backup and import: one place to import any supported file, one place to export.
 * Linked-folder recovery is shown first because it blocks Espanso sync.
 */
@Composable
fun BackupSettingsPage(
    viewModel: MainViewModel,
    canUndoLastImport: Boolean,
    workspaceState: SourceWorkspaceState,
    snackbarHostState: SnackbarHostState,
    actions: SettingsActions,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()

    if (workspaceState.permissionLost) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.settings_folder_permission_lost),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                workspaceState.issue?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
                Button(onClick = actions.chooseEspansoFolder) {
                    Icon(Icons.Default.Warning, null)
                    Text(stringResource(R.string.settings_relink_folder))
                }
            }
        }
    }

    SettingsSectionTitle(stringResource(R.string.ui_section_import))
    SettingsCard {
        Text(
            stringResource(R.string.ui_import_explain),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = actions.importFile, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Upload, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.ui_import_button))
        }
    }
    if (canUndoLastImport) SettingsRow(
        icon = Icons.Default.History,
        title = stringResource(R.string.settings_undo_import_title),
        summary = stringResource(R.string.settings_undo_import_subtitle),
        onClick = {
            viewModel.undoLastImport { result ->
                scope.launch {
                    snackbarHostState.showSnackbar(
                        result.fold(
                            onSuccess = { restored ->
                                resources.getString(R.string.ui_undid, restored)
                            },
                            onFailure = { resources.getString(R.string.ui_undo_failed, it.message.orEmpty()) },
                        ),
                    )
                }
            }
        },
    )

    SettingsSectionTitle(stringResource(R.string.ui_section_export))
    SettingsRow(
        icon = Icons.Default.Download,
        title = stringResource(R.string.ui_export_backup_title),
        summary = stringResource(R.string.ui_export_backup_summary),
        onClick = actions.exportJson,
    )
    SettingsRow(
        icon = Icons.Default.Download,
        title = stringResource(R.string.ui_export_csv_title),
        summary = stringResource(R.string.ui_export_csv_summary),
        onClick = actions.exportCsv,
    )
    SettingsRow(
        icon = Icons.Default.Download,
        title = stringResource(R.string.ui_export_espanso_title),
        summary = stringResource(R.string.ui_export_espanso_summary),
        onClick = actions.exportEspanso,
    )
}
