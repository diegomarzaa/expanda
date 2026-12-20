package dev.diego.expanda.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.SourceWorkspaceState
import dev.diego.expanda.service.ExpansionAccessibilityService
import dev.diego.expanda.ui.MainUiState
import dev.diego.expanda.ui.MainViewModel

/** Sub-pages of Settings. [ROOT] is the category list. */
enum class SettingsPage {
    ROOT, GENERAL, EXPANSION, APPEARANCE, BACKUP, ADVANCED;

    companion object {
        /** Restores a page from its saved name. Unknown names (older builds) fall back to the root list. */
        fun fromName(name: String): SettingsPage = entries.firstOrNull { it.name == name } ?: ROOT
    }
}

/** Actions that leave the settings tab (file pickers, system settings, overlays owned by the root). */
class SettingsActions(
    val openAccessibility: () -> Unit,
    val openBackgroundSettings: () -> Unit,
    val importFile: () -> Unit,
    val exportJson: () -> Unit,
    val exportCsv: () -> Unit,
    val exportEspanso: () -> Unit,
    val chooseEspansoFolder: () -> Unit,
    val openSnippetSource: () -> Unit,
    val openAbout: () -> Unit,
)

/** Settings tab: a category list, and one sub-page per category. Back returns to the list. */
@Composable
fun SettingsScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    serviceEnabled: Boolean,
    backgroundAllowed: Boolean,
    canUndoLastImport: Boolean,
    workspaceState: SourceWorkspaceState,
    snackbarHostState: SnackbarHostState,
    page: SettingsPage,
    onPageChange: (SettingsPage) -> Unit,
    actions: SettingsActions,
) {
    val serviceConnected by ExpansionAccessibilityService.isConnected.collectAsState()
    BackHandler(enabled = page != SettingsPage.ROOT) { onPageChange(SettingsPage.ROOT) }

    if (page == SettingsPage.ROOT) {
        SettingsCategoryList(
            state = state,
            serviceEnabled = serviceEnabled,
            serviceConnected = serviceConnected,
            onOpen = onPageChange,
            onOpenAbout = actions.openAbout,
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        SettingsSubpageHeader(title = stringResource(page.titleRes()), onBack = { onPageChange(SettingsPage.ROOT) })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
            when (page) {
                SettingsPage.GENERAL -> GeneralSettingsPage(
                    state = state,
                    viewModel = viewModel,
                    serviceEnabled = serviceEnabled,
                    serviceConnected = serviceConnected,
                    backgroundAllowed = backgroundAllowed,
                    actions = actions,
                )
                SettingsPage.EXPANSION -> ExpansionSettingsPage(state = state, viewModel = viewModel)
                SettingsPage.APPEARANCE -> AppearanceSettingsPage(state = state, viewModel = viewModel)
                SettingsPage.BACKUP -> BackupSettingsPage(
                    viewModel = viewModel,
                    canUndoLastImport = canUndoLastImport,
                    workspaceState = workspaceState,
                    snackbarHostState = snackbarHostState,
                    actions = actions,
                )
                SettingsPage.ADVANCED -> AdvancedSettingsPage(
                    state = state,
                    viewModel = viewModel,
                    serviceEnabled = serviceEnabled,
                    backgroundAllowed = backgroundAllowed,
                    actions = actions,
                )
                SettingsPage.ROOT -> Unit
            }
        }
    }
}

@Composable
private fun SettingsCategoryList(
    state: MainUiState,
    serviceEnabled: Boolean,
    serviceConnected: Boolean,
    onOpen: (SettingsPage) -> Unit,
    onOpenAbout: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
        SettingsRow(
            icon = Icons.Default.Settings,
            title = stringResource(R.string.ui_page_general),
            summary = stringResource(
                when {
                    !serviceEnabled -> R.string.ui_summary_service_off
                    !serviceConnected -> R.string.ui_service_disconnected_title
                    else -> R.string.ui_summary_service_on
                },
            ),
            onClick = { onOpen(SettingsPage.GENERAL) },
        )
        SettingsRow(
            icon = Icons.Default.TextFields,
            title = stringResource(R.string.ui_page_expansion),
            summary = stringResource(R.string.ui_summary_expansion),
            onClick = { onOpen(SettingsPage.EXPANSION) },
        )
        SettingsRow(
            icon = Icons.Default.Palette,
            title = stringResource(R.string.ui_page_appearance),
            summary = stringResource(R.string.ui_summary_appearance),
            onClick = { onOpen(SettingsPage.APPEARANCE) },
        )
        SettingsRow(
            icon = Icons.Default.ImportExport,
            title = stringResource(R.string.ui_page_backup),
            summary = stringResource(R.string.ui_summary_backup),
            onClick = { onOpen(SettingsPage.BACKUP) },
        )
        SettingsRow(
            icon = Icons.Default.Build,
            title = stringResource(R.string.ui_page_advanced),
            summary = stringResource(R.string.ui_summary_advanced),
            onClick = { onOpen(SettingsPage.ADVANCED) },
        )
        SettingsDivider()
        SettingsRow(
            icon = Icons.Default.Info,
            title = stringResource(R.string.ui_page_about),
            summary = stringResource(R.string.ui_summary_about),
            onClick = onOpenAbout,
        )
    }
}

private fun SettingsPage.titleRes(): Int = when (this) {
    SettingsPage.ROOT -> R.string.nav_settings
    SettingsPage.GENERAL -> R.string.ui_page_general
    SettingsPage.EXPANSION -> R.string.ui_page_expansion
    SettingsPage.APPEARANCE -> R.string.ui_page_appearance
    SettingsPage.BACKUP -> R.string.ui_page_backup
    SettingsPage.ADVANCED -> R.string.ui_page_advanced
}
