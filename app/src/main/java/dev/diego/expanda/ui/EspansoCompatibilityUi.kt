package dev.diego.expanda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.EspansoCheck
import dev.diego.expanda.data.EspansoCompatibility
import dev.diego.expanda.data.EspansoDifference
import dev.diego.expanda.data.EspansoLevel
import dev.diego.expanda.data.EspansoSourceFile
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch

internal fun EspansoLevel.labelRes(): Int = when (this) {
    EspansoLevel.SAME -> R.string.esp_same
    EspansoLevel.DIFFERENT -> R.string.esp_different
    EspansoLevel.EXPANDA_ONLY -> R.string.esp_expanda_only
    EspansoLevel.DESKTOP_ONLY -> R.string.esp_desktop_only
}

private fun EspansoDifference.textRes(): Int = when (this) {
    EspansoDifference.VARIABLES -> R.string.esp_diff_variables
    EspansoDifference.DISABLED -> R.string.esp_diff_disabled
    EspansoDifference.SAVES_NOTE -> R.string.esp_diff_note
    EspansoDifference.IMAGE -> R.string.esp_diff_image
    EspansoDifference.AUTOMATION -> R.string.esp_diff_automation
    EspansoDifference.CASE -> R.string.esp_diff_case
    EspansoDifference.DELIMITER -> R.string.esp_diff_delimiter
    EspansoDifference.APPS -> R.string.esp_diff_apps
    EspansoDifference.SEQUENTIAL -> R.string.esp_diff_sequential
    EspansoDifference.EXTRA_TRIGGERS -> R.string.esp_diff_triggers
}

/** Editor panel: what happens to this snippet on a computer. */
@Composable
internal fun EspansoCheckPanel(check: EspansoCheck) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(check.level.labelRes()), style = MaterialTheme.typography.titleMedium)
        if (check.differences.isEmpty()) Text(stringResource(R.string.esp_same_body))
        check.differences.forEach { Text("• " + stringResource(it.textRes())) }
    }
}

/** Explains what Espanso does with these snippets and filters the list by it. */
@Composable
internal fun EspansoFilterDialog(
    matches: List<TextMatch>,
    levelOf: (TextMatch) -> EspansoLevel,
    selected: EspansoLevel?,
    onSelect: (EspansoLevel?) -> Unit,
    onDismiss: () -> Unit,
) {
    val counts = remember(matches) { matches.groupingBy(levelOf).eachCount() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.esp_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.esp_intro), Modifier.padding(bottom = 8.dp))
                Choice(stringResource(R.string.esp_all, matches.size), selected == null) { onSelect(null) }
                EspansoLevel.entries.forEach { level ->
                    val count = counts[level] ?: 0
                    if (count > 0 || level != EspansoLevel.DESKTOP_ONLY) {
                        Choice("${stringResource(level.labelRes())} ($count)", selected == level) { onSelect(level) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) } },
    )
}

/** One dialog to export: which file, which format and what will change in Espanso. */
@Composable
internal fun EspansoExportDialog(
    files: List<EspansoSourceFile>,
    matches: List<TextMatch>,
    globalVariables: List<TemplateVariable>,
    standardOnly: Boolean,
    onStandardOnlyChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    /** Null exports everything together. */
    onExport: (EspansoSourceFile?) -> Unit,
) {
    var path by rememberSaveable { mutableStateOf<String?>(null) }
    val file = files.firstOrNull { it.relativePath == path } ?: files.singleOrNull()
    val checks = remember(matches, globalVariables, file) {
        matches.filter { file == null || it.sourceFile == file.relativePath }
            .map { EspansoCompatibility.check(it, globalVariables) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_export_source_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (files.size > 1) {
                    Choice(stringResource(R.string.ui_export_combined), file == null) { path = null }
                    files.forEach { item -> Choice(item.relativePath, file == item) { path = item.relativePath } }
                }
                ListItem(
                    modifier = Modifier.toggleable(standardOnly, role = Role.Switch, onValueChange = onStandardOnlyChange),
                    headlineContent = { Text(stringResource(R.string.settings_strict_espanso_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_strict_espanso_subtitle)) },
                    trailingContent = { Switch(checked = standardOnly, onCheckedChange = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
                Summary(checks, leavesDesktopOut = file == null && files.size > 1)
            }
        },
        confirmButton = { TextButton(onClick = { onExport(file) }) { Text(stringResource(R.string.esp_export)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun Summary(checks: List<EspansoCheck>, leavesDesktopOut: Boolean) {
    val levels = checks.groupingBy { it.level }.eachCount()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        EspansoLevel.entries.forEach { level ->
            levels[level]?.let { Text("${stringResource(level.labelRes())}: $it", style = MaterialTheme.typography.titleSmall) }
        }
        val differences = checks.flatMap { it.differences }.groupingBy { it }.eachCount()
        EspansoDifference.entries.forEach { difference ->
            differences[difference]?.let {
                Text("• ${stringResource(difference.textRes())} ($it)", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (leavesDesktopOut && EspansoLevel.DESKTOP_ONLY in levels) Text(
            stringResource(R.string.esp_combined_leaves_desktop),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
        headlineContent = { Text(label) },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
