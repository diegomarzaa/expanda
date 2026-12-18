package dev.diego.expanda.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.diego.expanda.R
import dev.diego.expanda.service.DeviceCapabilityInspector
import dev.diego.expanda.ui.MainUiState
import dev.diego.expanda.ui.MainViewModel
import dev.diego.expanda.ui.components.ConfirmationDialog
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.filled.Shield
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue

/**
 * Advanced: device compatibility, tests and diagnostics, Espanso files, export format,
 * and resets. Resets are destructive and therefore last.
 */
@Composable
fun AdvancedSettingsPage(
    state: MainUiState,
    viewModel: MainViewModel,
    serviceEnabled: Boolean,
    backgroundAllowed: Boolean,
    actions: SettingsActions,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val capabilities = remember(serviceEnabled, backgroundAllowed, state.settings) {
        DeviceCapabilityInspector.inspect(context)
    }
    val stats = viewModel.stats()
    var diagnosticsCopied by rememberSaveable { mutableStateOf(false) }
    var folderStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmStats by rememberSaveable { mutableStateOf(false) }
    var confirmResetAll by rememberSaveable { mutableStateOf(false) }

    val safeMode by viewModel.safeMode.collectAsState()
    SettingsSectionTitle(stringResource(R.string.ui_section_safe_mode))
    SettingsSwitchRow(
        icon = Icons.Default.Shield,
        title = stringResource(R.string.ui_safe_mode_title),
        summary = stringResource(R.string.ui_safe_mode_summary),
        checked = safeMode,
        onCheckedChange = viewModel::setSafeMode,
    )

    SettingsSectionTitle(stringResource(R.string.ui_section_compatibility))
    SettingsRow(
        icon = Icons.Default.PhoneAndroid,
        title = stringResource(R.string.ui_device_title),
        summary = stringResource(R.string.ui_device_summary, capabilities.manufacturer, capabilities.apiLevel),
    )
    SettingsRow(
        icon = Icons.Default.Tune,
        title = stringResource(R.string.ui_direct_input_title),
        summary = stringResource(
            if (capabilities.supportsAccessibilityIme) R.string.ui_direct_input_yes else R.string.ui_direct_input_no,
        ),
    )
    ExpandableDetails(title = stringResource(R.string.ui_technical_details)) {
        Text(
            stringResource(R.string.ui_details_build, capabilities.distributionFlavor.uppercase(), capabilities.apiLevel),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(capabilities.oemGuidanceSummary, style = MaterialTheme.typography.bodySmall)
    }

    SettingsSectionTitle(stringResource(R.string.ui_section_tests))
    SettingsRow(
        icon = Icons.Default.Info,
        title = stringResource(
            if (diagnosticsCopied) R.string.ui_diagnostics_copied_title else R.string.ui_copy_diagnostics_title,
        ),
        summary = stringResource(R.string.ui_copy_diagnostics_summary),
        onClick = {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(
                ClipData.newPlainText(
                    resources.getString(R.string.ui_diagnostics_label),
                    viewModel.diagnostics(serviceEnabled, backgroundAllowed),
                ),
            )
            diagnosticsCopied = true
        },
    )

    SettingsSectionTitle(stringResource(R.string.ui_section_espanso))
    SettingsRow(
        icon = Icons.Default.Code,
        title = stringResource(R.string.source_open_action),
        summary = stringResource(R.string.ui_open_source_summary),
        onClick = actions.openSnippetSource,
    )
    val linked = state.settings.espansoFolderUri != null
    SettingsRow(
        icon = Icons.Default.Folder,
        title = stringResource(if (linked) R.string.ui_change_folder_title else R.string.ui_link_folder_title),
        summary = stringResource(
            if (linked) R.string.ui_folder_linked_summary else R.string.ui_folder_none_summary,
        ),
        onClick = actions.chooseEspansoFolder,
    )
    if (linked) {
        SettingsRow(
            icon = Icons.Default.Sync,
            title = stringResource(R.string.ui_sync_now_title),
            summary = folderStatus,
            onClick = {
                folderStatus = resources.getString(R.string.ui_syncing)
                viewModel.syncEspansoFolder { result ->
                    folderStatus = result.fold(
                        onSuccess = { resources.getString(R.string.ui_sync_done, it.imported) },
                        onFailure = { resources.getString(R.string.ui_sync_failed, it.message.orEmpty()) },
                    )
                }
            },
        )
        SettingsRow(
            icon = Icons.Default.LinkOff,
            title = stringResource(R.string.ui_unlink_title),
            summary = stringResource(R.string.ui_unlink_summary),
            onClick = {
                viewModel.unlinkEspansoFolder()
                folderStatus = resources.getString(R.string.ui_unlinked)
            },
        )
    }

    SettingsSectionTitle(stringResource(R.string.ui_section_export))
    SettingsSwitchRow(
        icon = Icons.Default.ImportExport,
        title = stringResource(R.string.settings_strict_espanso_title),
        summary = stringResource(R.string.settings_strict_espanso_subtitle),
        checked = state.settings.strictEspansoExport,
        onCheckedChange = viewModel::setStrictEspansoExport,
    )

    SettingsSectionTitle(stringResource(R.string.ui_section_reset))
    SettingsRow(
        icon = Icons.Default.QueryStats,
        title = stringResource(R.string.ui_reset_stats_title),
        summary = pluralStringResource(R.plurals.ui_reset_stats_summary, stats.totalExpansions.toInt(), stats.totalExpansions),
        enabled = stats.totalExpansions > 0,
        destructive = true,
        onClick = { confirmStats = true },
    )
    SettingsRow(
        icon = Icons.Default.Delete,
        title = stringResource(R.string.ui_reset_all_title),
        summary = stringResource(R.string.ui_reset_all_summary),
        destructive = true,
        onClick = { confirmResetAll = true },
    )

    if (confirmStats) ConfirmationDialog(
        title = stringResource(R.string.ui_reset_stats_confirm_title),
        text = stringResource(R.string.ui_reset_stats_confirm_body),
        confirmLabel = stringResource(R.string.action_reset),
        destructive = true,
        onDismiss = { confirmStats = false },
        onConfirm = {
            viewModel.resetStatistics()
            confirmStats = false
        },
    )
    if (confirmResetAll) ConfirmationDialog(
        title = stringResource(R.string.ui_reset_all_confirm_title),
        text = stringResource(R.string.ui_reset_all_confirm_body),
        confirmLabel = stringResource(R.string.ui_reset_all_confirm_action),
        destructive = true,
        onDismiss = { confirmResetAll = false },
        onConfirm = {
            confirmResetAll = false
            viewModel.resetAllData()
        },
    )
}
