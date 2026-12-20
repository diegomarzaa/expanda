package dev.diego.expanda.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.ui.actions.shareActionsFile
import dev.diego.expanda.data.OnboardingStatus
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.ui.plugins.PluginListFacts
import dev.diego.expanda.ui.components.ConfirmationDialog
import dev.diego.expanda.ui.notes.QuickNotesPanel
import dev.diego.expanda.ui.onboarding.AccessibilityDisclosure
import dev.diego.expanda.ui.onboarding.BatteryDialog
import dev.diego.expanda.ui.onboarding.BatteryPrompt
import dev.diego.expanda.ui.onboarding.OnboardingDestination
import dev.diego.expanda.ui.onboarding.batteryPrompt
import dev.diego.expanda.ui.onboarding.shouldRecordBatteryAcknowledgement
import dev.diego.expanda.ui.plugins.PluginEmbeds
import dev.diego.expanda.ui.screens.ClipboardScreen
import dev.diego.expanda.ui.screens.PluginsScreen
import dev.diego.expanda.ui.settings.SettingsActions
import dev.diego.expanda.ui.settings.SettingsPage
import dev.diego.expanda.ui.settings.SettingsScreen
import dev.diego.expanda.ui.settings.SuggestionSettingsPanel
import dev.diego.expanda.ui.snippets.BulkTagEditorDialog
import dev.diego.expanda.ui.snippets.SnippetListScreen
import dev.diego.expanda.ui.snippets.SnippetSelectionBar
import dev.diego.expanda.ui.test.TestScreen
import dev.diego.expanda.ui.tutorial.TutorialScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

private enum class Destination(val labelRes: Int, val icon: ImageVector) {
    SNIPPETS(R.string.nav_snippets, Icons.Default.TextFields),
    ACTIONS(R.string.nav_actions, Icons.Default.Bolt),
    PLUGINS(R.string.nav_plugins, Icons.Default.Extension),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpandaApp(
    state: MainUiState,
    serviceEnabled: Boolean,
    backgroundAllowed: Boolean,
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    openNewSnippetRequest: Boolean = false,
    onNewSnippetRequestConsumed: () -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit,
    onOpenBackgroundSettings: () -> Unit,
    needsRestrictedSettings: Boolean = false,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onExportEspanso: () -> Unit,
    onImport: () -> Unit,
    onChooseEspansoFolder: () -> Unit,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val pagerState = rememberPagerState(pageCount = { Destination.entries.size })
    // A restored page index from an older layout must not crash: fall back to Snippets.
    val destination = Destination.entries.getOrElse(pagerState.currentPage) { Destination.SNIPPETS }
    var editing by remember { mutableStateOf<TextMatch?>(null) }
    var creating by remember { mutableStateOf(false) }
    // Set when the new snippet should save its text in this note destination.
    var creatingNoteFor by remember { mutableStateOf<String?>(null) }
    var pendingReplacement by remember { mutableStateOf<String?>(null) }
    var showPlayground by remember { mutableStateOf(false) }
    var showSource by remember { mutableStateOf(false) }
    var selectedSnippetIds by remember { mutableStateOf<Set<Long>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDeleteTags by remember { mutableStateOf(false) }
    var showTagEditor by remember { mutableStateOf(false) }
    var showCaseEditor by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var sourceInitialPath by remember { mutableStateOf<String?>(null) }
    var sourceInitialMatchIndex by remember { mutableStateOf<Int?>(null) }
    // Saved by name so a removed or renamed page never fails to restore.
    var settingsPageName by rememberSaveable { mutableStateOf(SettingsPage.ROOT.name) }
    val settingsPage = SettingsPage.fromName(settingsPageName)
    var pluginDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    var batteryDismissed by rememberSaveable { mutableStateOf(false) }
    var disclosureOverride by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    val rootFocusManager = LocalFocusManager.current
    val rootKeyboardController = LocalSoftwareKeyboardController.current
    val showDisclosure = disclosureOverride ?: !state.settings.consentAccepted
    val visibleIds = state.visibleMatches.map(TextMatch::id).toSet()
    val selectedVisibleIds = selectedSnippetIds.orEmpty() intersect visibleIds
    val selectedSnippets = state.visibleMatches.filter { it.id in selectedVisibleIds }
    val sourceFiles by viewModel.sourceFiles.collectAsState()
    val plugins by viewModel.plugins.collectAsState()
    val safeMode by viewModel.safeMode.collectAsState()
    val captureTargets by viewModel.captureTargets.collectAsState()
    val canUndoLastImport by viewModel.canUndoLastImport.collectAsState()
    val workspaceState by viewModel.workspaceState.collectAsState()
    val actionIds = remember { ActionEngine.definitions.map { it.id }.toSet() }
    val actionShortcuts = remember { ActionEngine.definitions.map { it.shortcut } }
    // Everything that already reacts to typing, so a note shortcut cannot hide it.
    val reservedTriggers = remember(state.matches, state.settings.commandPaletteTrigger, state.settings.searchTrigger) {
        (actionShortcuts + state.settings.commandPaletteTrigger + state.settings.searchTrigger +
            state.matches.flatMap(TextMatch::textTriggers)).map(String::trim).filter(String::isNotEmpty)
    }
    val activePluginIds = remember(plugins) {
        plugins.filter { it.isActive }.mapTo(hashSetOf()) { it.descriptor.id }
    }
    val genericError = stringResource(R.string.ui_error_generic)
    val consentError = stringResource(R.string.ui_consent_failed)

    val pendingActionImport by viewModel.pendingActionImport.collectAsState()
    val actionImportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) scope.launch {
            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
            }
            if (text == null || !viewModel.offerActionImport(text)) {
                snackbarHostState.showSnackbar(resources.getString(R.string.act_import_failed))
            }
        }
    }

    fun exitSelection() { selectedSnippetIds = null }

    fun openSource(path: String? = null, matchIndex: Int? = null) {
        sourceInitialPath = path
        sourceInitialMatchIndex = matchIndex
        showSource = true
    }

    fun leaveSource() {
        showSource = false
        sourceInitialPath = null
        sourceInitialMatchIndex = null
    }

    fun navigateTo(target: Destination) {
        scope.launch { pagerState.animateScrollToPage(target.ordinal) }
    }

    fun openPlugin(id: String?) {
        // Text actions have their own tab now; their plugin entry just leads there.
        if (id == BuiltInPlugins.TEXT_ACTIONS) {
            pluginDetailId = null
            navigateTo(Destination.ACTIONS)
            return
        }
        pluginDetailId = id
        navigateTo(Destination.PLUGINS)
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { page ->
            rootFocusManager.clearFocus(force = true)
            rootKeyboardController?.hide()
            if (page != Destination.SNIPPETS.ordinal) {
                viewModel.setSearch("")
                exitSelection()
            }
        }
    }
    // A shared actions file opened from anywhere is reviewed in the Actions tab.
    LaunchedEffect(pendingActionImport != null) {
        if (pendingActionImport != null) pagerState.animateScrollToPage(Destination.ACTIONS.ordinal)
    }
    pendingActionImport?.let { incoming ->
        dev.diego.expanda.ui.actions.ActionImportDialog(
            incoming = incoming,
            onConfirm = {
                val result = viewModel.confirmActionImport()
                scope.launch {
                    snackbarHostState.showSnackbar(
                        when {
                            result == null || result.added == 0 -> resources.getString(R.string.act_import_nothing)
                            result.switchedOff > 0 -> resources.getString(R.string.act_import_done_off, result.added, result.switchedOff)
                            else -> resources.getString(R.string.act_import_done, result.added)
                        },
                    )
                }
            },
            onDismiss = viewModel::dismissActionImport,
        )
    }
    LaunchedEffect(visibleIds) {
        selectedSnippetIds?.let { selectedSnippetIds = it intersect visibleIds }
    }
    LaunchedEffect(backgroundAllowed, state.settings.backgroundSetupAcknowledged) {
        if (shouldRecordBatteryAcknowledgement(backgroundAllowed, state.settings.backgroundSetupAcknowledged)) {
            viewModel.acknowledgeBackgroundSetup()
        }
    }
    BackHandler(enabled = selectedSnippetIds != null && !showSource && !showPlayground) { exitSelection() }

    LaunchedEffect(openNewSnippetRequest) {
        if (openNewSnippetRequest) {
            showSource = false
            showPlayground = false
            pagerState.scrollToPage(Destination.SNIPPETS.ordinal)
            creating = true
            onNewSnippetRequestConsumed()
        }
    }

    if (creating || editing != null) {
        SnippetEditorScreen(
            initial = editing,
            availableSnippets = state.matches,
            globalVariables = state.settings.globalVariables,
            onGlobalVariablesChanged = viewModel::setGlobalVariables,
            snackbarHostState = snackbarHostState,
            activePluginIds = activePluginIds,
            captureTargets = captureTargets,
            onSaveCaptureTargets = viewModel::saveCaptureTargets,
            initialCaptureTargetId = creatingNoteFor,
            newSnippetCase = state.settings.newSnippetCase,
            reservedTriggers = reservedTriggers,
            onSaveImageBytes = viewModel::saveImageSnippetPng,
            initialReplacement = pendingReplacement,
            onDismiss = { creating = false; creatingNoteFor = null; editing = null; pendingReplacement = null },
            onSave = { match, onError ->
                viewModel.save(
                    match,
                    onSuccess = { creating = false; creatingNoteFor = null; editing = null; pendingReplacement = null },
                    onError = onError,
                )
            },
        )
        return
    }

    if (showSource) {
        BackHandler { leaveSource() }
        SnippetSourceScreen(
            files = sourceFiles,
            linkedFolderUri = state.settings.espansoFolderUri,
            initialPath = sourceInitialPath,
            initialMatchIndex = sourceInitialMatchIndex,
            onDismiss = ::leaveSource,
            onApply = viewModel::applySnippetSource,
            onChooseFolder = onChooseEspansoFolder,
            onSyncFolder = { callback ->
                viewModel.syncEspansoFolder { result ->
                    callback(result.map { it.imported })
                }
            },
        )
        return
    }

    if (showPlayground) {
        BackHandler { showPlayground = false }
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { showPlayground = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                        }
                    },
                    title = { Text(stringResource(R.string.ui_test_snippets)) },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            Box(Modifier.fillMaxSize().padding(innerPadding)) {
                TestScreen(
                    serviceEnabled = serviceEnabled,
                    active = true,
                    matches = state.matches,
                    settings = state.settings,
                )
            }
        }
        return
    }

    if (state.matchesLoaded && state.onboarding.status == OnboardingStatus.ACTIVE) {
        TutorialScreen(
            step = state.onboarding.step,
            onStepChange = viewModel::setTutorialStep,
            consentAccepted = state.settings.consentAccepted,
            onConsentAccepted = viewModel::acceptConsent,
            serviceEnabled = serviceEnabled,
            needsRestrictedSettings = needsRestrictedSettings,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            folderLinked = state.settings.espansoFolderUri != null,
            sourceFileCount = sourceFiles.size,
            matchCount = state.matches.count(TextMatch::runsOnAndroid),
            onChooseFolder = onChooseEspansoFolder,
            onFinish = { target ->
                viewModel.finishWorkspaceSetup()
                viewModel.completeTutorial()
                when (target) {
                    null -> Unit
                    OnboardingDestination.SNIPPETS -> navigateTo(Destination.SNIPPETS)
                    OnboardingDestination.PLUGINS -> openPlugin(null)
                    OnboardingDestination.TEXT_ACTIONS -> openPlugin(BuiltInPlugins.TEXT_ACTIONS)
                    OnboardingDestination.CLIPBOARD -> openPlugin(BuiltInPlugins.CLIPBOARD_HISTORY)
                    OnboardingDestination.COMMAND_PALETTE -> openPlugin(BuiltInPlugins.COMMAND_PALETTE)
                }
            },
        )
        return
    }

    Scaffold(
        topBar = {
            ExpandaTopBar(
                section = stringResource(destination.labelRes),
                onHelp = { showAbout = true },
                onTest = if (destination == Destination.SNIPPETS) ({ showPlayground = true }) else null,
            )
        },
        bottomBar = {
            Column {
                if (destination == Destination.SNIPPETS && selectedSnippetIds != null) {
                    val enable = selectedSnippets.isNotEmpty() && !selectedSnippets.all(TextMatch::enabled)
                    SnippetSelectionBar(
                        selectedCount = selectedVisibleIds.size,
                        visibleCount = visibleIds.size,
                        enableSelected = enable,
                        onClose = ::exitSelection,
                        onSelectAll = { selectedSnippetIds = visibleIds },
                        onDeselectAll = { selectedSnippetIds = emptySet() },
                        onDuplicate = {
                            viewModel.duplicate(selectedVisibleIds)
                            exitSelection()
                        },
                        onDelete = {
                            if (selectedVisibleIds.size > 1) confirmDelete = true
                            else selectedVisibleIds.firstOrNull()?.let {
                                viewModel.delete(it)
                                exitSelection()
                            }
                        },
                        onToggleEnabled = {
                            viewModel.setEnabled(selectedVisibleIds, enable)
                            exitSelection()
                        },
                        onEditCase = { showCaseEditor = true },
                        onEditTags = { showTagEditor = true },
                        onDeleteTags = { confirmDeleteTags = true },
                    )
                }
                NavigationBar {
                    Destination.entries.forEach { item ->
                        NavigationBarItem(
                            selected = destination == item,
                            onClick = { navigateTo(item) },
                            icon = { Icon(item.icon, null) },
                            label = { Text(stringResource(item.labelRes)) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (destination == Destination.SNIPPETS && selectedSnippetIds == null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallFloatingActionButton(
                        onClick = { openSource() },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Icon(Icons.Default.Code, contentDescription = stringResource(R.string.source_open_action))
                    }
                    FloatingActionButton(onClick = { creating = true }) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.ui_new_snippet))
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().padding(padding),
            beyondViewportPageCount = 1,
        ) { page ->
            when (Destination.entries[page]) {
                Destination.SNIPPETS -> SnippetListScreen(
                    state = state,
                    viewModel = viewModel,
                    serviceEnabled = serviceEnabled,
                    needsRestrictedSettings = needsRestrictedSettings,
                    onOpenAccessibility = onOpenAccessibilitySettings,
                    selectedIds = selectedSnippetIds,
                    onSelectedIdsChange = { selectedSnippetIds = it },
                    snackbarHostState = snackbarHostState,
                    onOpenNotes = { openPlugin(BuiltInPlugins.QUICK_CAPTURE) },
                    onEdit = { match ->
                        if (match.canEditVisually && match.runsOnAndroid) {
                            editing = match
                        } else {
                            openSource(match.sourceFile, match.sourceMatchIndex)
                        }
                    },
                    onCreate = { creating = true },
                    onImport = onImport,
                )
                Destination.ACTIONS -> ActionCatalogScreen(
                    enabledIds = state.enabledActionIds,
                    shortcutOverrides = state.actionShortcutOverrides,
                    onSetEnabled = viewModel::setActionEnabled,
                    onSetAllEnabled = viewModel::setAllActionsEnabled,
                    onSetShortcut = viewModel::setActionShortcut,
                    onResetShortcut = viewModel::resetActionShortcut,
                    userActions = state.userActions,
                    onSaveCustom = viewModel::saveCustomReplacement,
                    onSaveScript = viewModel::saveUserScript,
                    onSaveChain = viewModel::saveActionChain,
                    onDeleteUserAction = viewModel::deleteUserAction,
                    scriptsConsented = viewModel::scriptsConsented,
                    onConsentScripts = viewModel::consentToScripts,
                    onShareActions = { ids, name ->
                        runCatching { shareActionsFile(context, viewModel.shareActionsJson(ids), name) }
                            .onFailure { err -> scope.launch { snackbarHostState.showSnackbar(err.message ?: genericError) } }
                    },
                    onImportActions = { actionImportLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    actionOptions = state.actionOptions,
                    onSetOption = viewModel::setActionOption,
                    onResetOption = viewModel::resetActionOption,
                )
                Destination.PLUGINS -> PluginsScreen(
                    plugins = plugins,
                    safeMode = safeMode,
                    facts = PluginListFacts(
                        actionsEnabled = state.enabledActionIds.count { it in actionIds },
                        actionsTotal = actionIds.size,
                        paletteTrigger = state.settings.commandPaletteTrigger,
                        clipboardCount = state.clipboardEntries.size,
                        noteDestinations = captureTargets.map { it.name },
                        stats = viewModel.stats(),
                    ),
                    detailId = pluginDetailId,
                    onDetailIdChange = { if (it == BuiltInPlugins.TEXT_ACTIONS) openPlugin(it) else pluginDetailId = it },
                    embeds = PluginEmbeds(
                        textActions = {},
                        clipboard = { modifier ->
                            ClipboardScreen(
                                entries = state.clipboardEntries,
                                enabled = state.settings.clipboardHistoryEnabled,
                                onToggleEnabled = viewModel::setClipboardHistoryEnabled,
                                onTogglePin = viewModel::setClipboardPinned,
                                onDelete = viewModel::deleteClipboard,
                                onClearUnpinned = { viewModel.clearClipboard(keepPinned = true) },
                                onCreateSnippetFromText = { text ->
                                    pendingReplacement = text
                                    editing = null
                                    creating = true
                                },
                                modifier = modifier,
                            )
                        },
                        suggestions = {
                            SuggestionSettingsPanel(
                                settings = state.settings,
                                onEnabledChanged = viewModel::setSuggestionEnabled,
                                onCompactChanged = viewModel::setSuggestionCompactList,
                                onMinCharsChanged = viewModel::setSuggestionMinChars,
                                onMaxHeightChanged = viewModel::setSuggestionMaxHeightDp,
                                onWidthChanged = viewModel::setSuggestionWidthFraction,
                                onResizeHandleChanged = viewModel::setSuggestionResizeHandleEnabled,
                                showAdditionalOptions = true,
                                onShowActionsChanged = viewModel::setSuggestionShowActions,
                                onMatchFromBeginningChanged = viewModel::setMatchFromBeginning,
                                showMasterSwitch = false,
                            )
                        },
                        quickNotes = {
                            QuickNotesPanel(
                                viewModel = viewModel,
                                snackbarHostState = snackbarHostState,
                                paletteTrigger = state.settings.commandPaletteTrigger.trim()
                                    .takeIf { it.isNotEmpty() && BuiltInPlugins.COMMAND_PALETTE in activePluginIds },
                                reservedTriggers = reservedTriggers,
                                onOpenPalette = { openPlugin(BuiltInPlugins.COMMAND_PALETTE) },
                                onCreateNoteSnippet = {
                                    creatingNoteFor = captureTargets.firstOrNull()?.id
                                    creating = true
                                },
                            )
                        },
                    ),
                    paletteTrigger = state.settings.commandPaletteTrigger,
                    searchTrigger = state.settings.searchTrigger,
                    actionShortcuts = actionShortcuts + captureTargets.map { it.trigger }.filter(String::isNotBlank),
                    snackbarHostState = snackbarHostState,
                    onSaveTriggers = { search, palette ->
                        viewModel.setSearchTrigger(search)
                        viewModel.setCommandPaletteTrigger(palette)
                    },
                    onSetSafeMode = viewModel::setSafeMode,
                    onSetPluginEnabled = { id, enabled ->
                        viewModel.setPluginEnabled(id, enabled).onFailure { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.message ?: genericError) }
                        }
                    },
                    onGrantExternalConsent = { id, caps ->
                        viewModel.grantExternalPluginConsent(id, caps).onFailure { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.message ?: consentError) }
                        }
                    },
                    onRevokeExternalConsent = viewModel::revokeExternalPluginConsent,
                    onInstallPackBytes = { bytes ->
                        viewModel.installDeclarativePluginPack(bytes) { res ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    res.fold(
                                        onSuccess = { resources.getString(R.string.ui_pack_installed, it.descriptor.name) },
                                        onFailure = { it.message ?: genericError },
                                    ),
                                )
                            }
                        }
                    },
                    onUninstallPack = viewModel::uninstallDeclarativePluginPack,
                    onRefreshPlugins = viewModel::refreshPlugins,
                    onResetStatistics = viewModel::resetStatistics,
                )
                Destination.SETTINGS -> SettingsScreen(
                    state = state,
                    viewModel = viewModel,
                    serviceEnabled = serviceEnabled,
                    backgroundAllowed = backgroundAllowed,
                    canUndoLastImport = canUndoLastImport,
                    workspaceState = workspaceState,
                    snackbarHostState = snackbarHostState,
                    page = settingsPage,
                    onPageChange = { settingsPageName = it.name },
                    actions = SettingsActions(
                        openAccessibility = onOpenAccessibilitySettings,
                        openBackgroundSettings = onOpenBackgroundSettings,
                        importFile = onImport,
                        exportJson = onExportJson,
                        exportCsv = onExportCsv,
                        exportEspanso = onExportEspanso,
                        chooseEspansoFolder = onChooseEspansoFolder,
                        openSnippetSource = { openSource() },
                        openAbout = { showAbout = true },
                    ),
                )
            }
        }
    }

    if (confirmDelete) ConfirmationDialog(
        title = pluralStringResource(R.plurals.ui_delete_snippets_title, selectedVisibleIds.size, selectedVisibleIds.size),
        text = stringResource(R.string.ui_delete_snippets_body),
        confirmLabel = stringResource(R.string.ui_action_delete),
        destructive = true,
        onDismiss = { confirmDelete = false },
        onConfirm = {
            viewModel.delete(selectedVisibleIds)
            confirmDelete = false
            exitSelection()
        },
    )
    if (confirmDeleteTags) ConfirmationDialog(
        title = pluralStringResource(R.plurals.ui_remove_tags_title, selectedVisibleIds.size, selectedVisibleIds.size),
        text = stringResource(R.string.ui_remove_tags_body),
        confirmLabel = stringResource(R.string.ui_action_remove_tags),
        destructive = true,
        onDismiss = { confirmDeleteTags = false },
        onConfirm = {
            viewModel.clearTags(selectedVisibleIds)
            confirmDeleteTags = false
            exitSelection()
        },
    )
    if (showCaseEditor) CaseModeDialog(
        title = stringResource(R.string.editor_opt_case),
        selected = selectedSnippets.map { it.options.caseMode }.distinct().singleOrNull(),
        onDismiss = { showCaseEditor = false },
        onSelect = { mode ->
            viewModel.setCaseMode(selectedVisibleIds, mode) { result ->
                val text = result.fold(
                    onSuccess = { (changed, left) ->
                        if (left > 0) resources.getString(R.string.ui_case_changed_some, changed, left)
                        else resources.getString(R.string.ui_case_changed, changed)
                    },
                    onFailure = { it.message ?: resources.getString(R.string.ui_case_failed) },
                )
                scope.launch { snackbarHostState.showSnackbar(text) }
            }
            showCaseEditor = false
            exitSelection()
        },
    )
    if (showTagEditor) BulkTagEditorDialog(
        selected = selectedSnippets,
        allTags = state.tags,
        onDismiss = { showTagEditor = false },
        onApply = { add, remove ->
            viewModel.updateTags(selectedVisibleIds, add, remove)
            showTagEditor = false
            exitSelection()
        },
    )
    if (showAbout) AboutExpandaSheet(
        onDismiss = { showAbout = false },
        onReplayIntro = {
            showAbout = false
            viewModel.showTutorial()
        },
    )

    // Consent comes before the battery prompt; both appear only in the main UI.
    if (showDisclosure) AccessibilityDisclosure(
        needsRestrictedSettings = needsRestrictedSettings,
        onDismiss = { disclosureOverride = false },
        onAccept = {
            viewModel.acceptConsent()
            disclosureOverride = false
            onOpenAccessibilitySettings()
        },
    )
    else if (batteryPrompt(
            exempt = backgroundAllowed,
            acknowledged = state.settings.backgroundSetupAcknowledged,
            dismissedThisSession = batteryDismissed,
        ) == BatteryPrompt.SHOW
    ) BatteryDialog(
        exempt = backgroundAllowed,
        onOpenSettings = onOpenBackgroundSettings,
        onLater = { batteryDismissed = true },
    )
}
