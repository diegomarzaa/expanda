package dev.diego.expanda.ui.plugins

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.DashboardStats
import dev.diego.expanda.plugin.CommandTriggerRules
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.ui.settings.SettingsRow
import dev.diego.expanda.ui.settings.SettingsDivider

/** Command palette: the palette trigger and the inline search trigger, validated before saving. */
@Composable
internal fun CommandPaletteSettings(
    paletteTrigger: String,
    searchTrigger: String,
    actionShortcuts: Collection<String>,
    onSave: (search: String, palette: String) -> Unit,
) {
    var palette by rememberSaveable(paletteTrigger) { mutableStateOf(paletteTrigger) }
    var search by rememberSaveable(searchTrigger) { mutableStateOf(searchTrigger) }
    val paletteError = triggerError(palette, search, actionShortcuts)
    val searchError = triggerError(search, palette, actionShortcuts)
    val changed = palette.trim() != paletteTrigger || search.trim() != searchTrigger
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = palette,
            onValueChange = { palette = it },
            label = { Text(stringResource(R.string.plg_palette_trigger_label)) },
            placeholder = { Text(",,") },
            singleLine = true,
            isError = paletteError != null,
            supportingText = { if (paletteError != null) Text(paletteError) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text(stringResource(R.string.plg_search_trigger_label)) },
            placeholder = { Text(".search") },
            singleLine = true,
            isError = searchError != null,
            supportingText = { if (searchError != null) Text(searchError) },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { onSave(search.trim(), palette.trim()) },
            enabled = changed && paletteError == null && searchError == null,
        ) {
            Text(stringResource(R.string.plg_trigger_save))
        }
    }
}

@Composable
private fun triggerError(value: String, other: String, shortcuts: Collection<String>): String? {
    val problem = CommandTriggerRules.check(value, other, shortcuts) ?: return null
    return when (problem) {
        CommandTriggerRules.Problem.TOO_SHORT -> stringResource(R.string.plg_trigger_err_short)
        CommandTriggerRules.Problem.TOO_LONG -> stringResource(R.string.plg_trigger_err_long, CommandTriggerRules.MAX_LENGTH)
        CommandTriggerRules.Problem.HAS_SPACE -> stringResource(R.string.plg_trigger_err_space)
        CommandTriggerRules.Problem.SAME_AS_OTHER -> stringResource(R.string.plg_trigger_err_same)
        CommandTriggerRules.Problem.CONFLICTS_WITH_ACTION -> stringResource(R.string.plg_trigger_err_conflict)
    }
}

/** Quick capture: where the notes go. */
@Composable
internal fun QuickCaptureSettings(
    captureTargets: List<CaptureTargetConfig>,
    onPickCaptureFolder: () -> Unit,
) {
    val linked = !captureTargets.firstOrNull()?.treeUri.isNullOrBlank()
    SettingsRow(
        icon = Icons.Default.Folder,
        title = stringResource(R.string.plg_qc_folder_title),
        summary = stringResource(
            if (linked) R.string.plg_summary_capture_linked else R.string.plg_summary_capture_none,
        ),
        onClick = onPickCaptureFolder,
    )
}

/** Statistics: the counter and a reset. The on/off switch lives at the top of the screen. */
@Composable
internal fun StatisticsSettings(stats: DashboardStats, onResetStatistics: () -> Unit) {
    val count = stats.totalExpansions.toInt()
    SettingsRow(
        icon = Icons.Default.QueryStats,
        title = pluralStringResource(R.plurals.plg_stats_expansions, count, count),
    )
    SettingsDivider()
    SettingsRow(
        icon = Icons.Default.Delete,
        title = stringResource(R.string.plg_stats_reset),
        destructive = true,
        enabled = stats.totalExpansions > 0,
        onClick = onResetStatistics,
    )
}

/** Image snippets: one sentence on how it is used. */
@Composable
internal fun ImageSnippetsInfo() {
    Text(
        stringResource(R.string.plg_image_howto),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
}


