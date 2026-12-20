package dev.diego.expanda.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.CaseMode
import dev.diego.expanda.ui.AppExclusionPicker
import dev.diego.expanda.ui.CaseModeDialog
import dev.diego.expanda.ui.MainUiState
import dev.diego.expanda.ui.MainViewModel
import dev.diego.expanda.ui.settings.SuggestionSettingsPanel

/** General: service status, pause, language, and app exclusions. */
@Composable
fun GeneralSettingsPage(
    state: MainUiState,
    viewModel: MainViewModel,
    serviceEnabled: Boolean,
    serviceConnected: Boolean,
    backgroundAllowed: Boolean,
    actions: SettingsActions,
) {
    val context = LocalContext.current
    var language by remember { mutableStateOf(AppLocale.current(context)) }
    var showLanguage by rememberSaveable { mutableStateOf(false) }
    var showExcluded by rememberSaveable { mutableStateOf(false) }

    SettingsCard {
        Text(
            stringResource(R.string.ui_service_status_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(
                when {
                    !serviceEnabled -> R.string.ui_service_off_body
                    !serviceConnected -> R.string.ui_service_disconnected_body
                    else -> R.string.ui_service_on_body
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!serviceEnabled || !serviceConnected) {
            Button(onClick = actions.openAccessibility, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_open_accessibility))
            }
        }
    }

    SettingsSwitchRow(
        icon = Icons.Default.PlayArrow,
        title = stringResource(R.string.ui_expansion_master_title),
        summary = stringResource(R.string.ui_expansion_master_summary),
        checked = state.settings.expansionEnabled,
        onCheckedChange = viewModel::setExpansionEnabled,
    )
    SettingsRow(
        icon = Icons.Default.PauseCircle,
        title = stringResource(
            if (state.settings.isPaused) R.string.ui_resume_now else R.string.ui_pause_hour,
        ),
        summary = stringResource(
            if (state.settings.isPaused) R.string.ui_paused_summary else R.string.ui_pause_summary,
        ),
        onClick = {
            if (state.settings.isPaused) viewModel.resume() else viewModel.pauseFor(60 * 60 * 1000L)
        },
    )
    SettingsRow(
        icon = Icons.Default.BatteryStd,
        title = stringResource(R.string.ui_background_title),
        summary = stringResource(
            if (backgroundAllowed) R.string.ui_background_ok else R.string.ui_background_needed,
        ),
        onClick = actions.openBackgroundSettings,
    )
    SettingsDivider()
    SettingsRow(
        icon = Icons.Default.Language,
        title = stringResource(R.string.ui_language_title),
        summary = if (language == AppLanguage.SYSTEM) stringResource(R.string.ui_language_system)
        else language.nativeName,
        onClick = { showLanguage = true },
    )
    SettingsRow(
        icon = Icons.Default.Apps,
        title = stringResource(R.string.ui_excluded_title),
        summary = if (state.settings.globallyExcludedPackages.isEmpty()) {
            stringResource(R.string.ui_excluded_none)
        } else {
            stringResource(R.string.ui_excluded_count, state.settings.globallyExcludedPackages.size)
        },
        onClick = { showExcluded = true },
    )

    if (showLanguage) LanguageDialog(
        current = language,
        onSelect = { selected ->
            showLanguage = false
            if (selected != language) {
                language = selected
                context.findActivity()?.let { AppLocale.apply(it, selected) }
            }
        },
        onDismiss = { showLanguage = false },
    )
    if (showExcluded) AppExclusionPicker(
        title = stringResource(R.string.ui_excluded_dialog_title),
        selectedPackages = state.settings.globallyExcludedPackages,
        onDismiss = { showExcluded = false },
        onSave = {
            viewModel.setGloballyExcludedPackages(it)
            showExcluded = false
        },
    )
}

/** Expansion: the few typing-feedback switches. Triggers and suggestions live in their plugins. */
@Composable
fun ExpansionSettingsPage(state: MainUiState, viewModel: MainViewModel) {
    var chooseCase by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        icon = Icons.Default.FormatSize,
        title = stringResource(R.string.ui_new_snippet_case),
        summary = stringResource(
            when (state.settings.newSnippetCase) {
                CaseMode.ANY -> R.string.editor_case_any
                CaseMode.COPY -> R.string.editor_case_copy
                CaseMode.EXACT -> R.string.editor_case_exact
            },
        ),
        onClick = { chooseCase = true },
    )
    if (chooseCase) CaseModeDialog(
        title = stringResource(R.string.ui_new_snippet_case),
        selected = state.settings.newSnippetCase,
        onDismiss = { chooseCase = false },
        onSelect = {
            viewModel.setNewSnippetCase(it)
            chooseCase = false
        },
    )
    SettingsSwitchRow(
        icon = Icons.Default.Vibration,
        title = stringResource(R.string.ui_haptic_title),
        checked = state.settings.hapticFeedback,
        onCheckedChange = viewModel::setHapticFeedback,
    )
    SettingsSwitchRow(
        icon = Icons.Default.Build,
        title = stringResource(R.string.ui_paste_fallback_title),
        summary = stringResource(R.string.ui_paste_fallback_summary),
        checked = state.settings.pasteFallbackEnabled,
        onCheckedChange = viewModel::setPasteFallbackEnabled,
    )
    SettingsSwitchRow(
        icon = Icons.Default.Keyboard,
        title = stringResource(R.string.ui_undo_expansion_title),
        summary = stringResource(R.string.ui_undo_expansion_summary),
        checked = state.settings.undoExpansionOnBackspace,
        onCheckedChange = viewModel::setUndoExpansionOnBackspace,
    )
}
