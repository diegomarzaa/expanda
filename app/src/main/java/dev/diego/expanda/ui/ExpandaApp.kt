package dev.diego.expanda.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.roundToInt
import dev.diego.expanda.BuildConfig
import dev.diego.expanda.R
import dev.diego.expanda.data.ColorSchemeMode
import dev.diego.expanda.data.ExampleSnippets
import dev.diego.expanda.data.OnboardingStatus
import dev.diego.expanda.data.SettingsRepository
import dev.diego.expanda.data.SnippetSortMode
import dev.diego.expanda.data.SourceWorkspaceState
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.ThemeMode
import dev.diego.expanda.service.DeviceCapabilityInspector
import dev.diego.expanda.ui.screens.ClipboardScreen
import dev.diego.expanda.ui.screens.PluginsScreen
import dev.diego.expanda.ui.settings.SuggestionSettingsPanel
import dev.diego.expanda.ui.test.TestScreen
import dev.diego.expanda.ui.tutorial.WorkspaceOnboardingScreen
import dev.diego.expanda.ui.tutorial.TutorialScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private enum class Destination(val labelRes: Int, val icon: ImageVector) {
    SNIPPETS(R.string.nav_snippets, Icons.Default.TextFields),
    CLIPBOARD(R.string.nav_clipboard, Icons.Default.ContentPaste),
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
    val pagerState = rememberPagerState(pageCount = { Destination.entries.size })
    val destination = Destination.entries[pagerState.currentPage]
    var editing by remember { mutableStateOf<TextMatch?>(null) }
    var creating by remember { mutableStateOf(false) }
    var showPlayground by remember { mutableStateOf(false) }
    var showSource by remember { mutableStateOf(false) }
    var showSnippetSearch by remember { mutableStateOf(false) }
    var selectedSnippetIds by remember { mutableStateOf<Set<Long>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDeleteTags by remember { mutableStateOf(false) }
    var showTagEditor by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var sourceInitialPath by remember { mutableStateOf<String?>(null) }
    var sourceInitialMatchIndex by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val rootFocusManager = LocalFocusManager.current
    val rootKeyboardController = LocalSoftwareKeyboardController.current
    var disclosureOverride by remember { mutableStateOf<Boolean?>(null) }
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
    val activePluginIds = remember(plugins) {
        plugins.filter { it.isActive }.mapTo(hashSetOf()) { it.descriptor.id }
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

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { page ->
            rootFocusManager.clearFocus(force = true)
            rootKeyboardController?.hide()
            if (page != Destination.SNIPPETS.ordinal) {
                showSnippetSearch = false
                viewModel.setSearch("")
                exitSelection()
            }
        }
    }
    LaunchedEffect(visibleIds) {
        selectedSnippetIds?.let { selectedSnippetIds = it intersect visibleIds }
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
            onSaveImageBytes = viewModel::saveImageSnippetPng,
            onDismiss = { creating = false; editing = null },
            onSave = { match ->
                viewModel.save(
                    match,
                    onSuccess = { creating = false; editing = null },
                    onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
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
            embedded = false,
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
                    title = { Text(stringResource(R.string.playground_title)) },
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
            settings = state.settings,
            onStepChange = viewModel::setTutorialStep,
            onSuggestionEnabledChanged = viewModel::setSuggestionEnabled,
            onSuggestionCompactChanged = viewModel::setSuggestionCompactList,
            onSuggestionMinCharsChanged = viewModel::setSuggestionMinChars,
            onSuggestionMaxHeightChanged = viewModel::setSuggestionMaxHeightDp,
            onSuggestionWidthChanged = viewModel::setSuggestionWidthFraction,
            onSuggestionResizeHandleChanged = viewModel::setSuggestionResizeHandleEnabled,
            onDone = viewModel::completeTutorial,
            serviceEnabled = serviceEnabled,
            needsRestrictedSettings = needsRestrictedSettings,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
        )
        return
    }

    if (state.matchesLoaded && !state.onboarding.workspaceReady) {
        WorkspaceOnboardingScreen(
            folderLinked = state.settings.espansoFolderUri != null,
            sourceFileCount = sourceFiles.size,
            matchCount = state.matches.count(TextMatch::runsOnAndroid),
            onChooseFolder = onChooseEspansoFolder,
            onDone = viewModel::finishWorkspaceSetup,
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { ExpandaAppTitle(stringResource(destination.labelRes)) { showAbout = true } },
                actions = {
                    if (destination == Destination.SNIPPETS) {
                        IconButton(onClick = { openSource() }) {
                            Icon(Icons.Default.Code, stringResource(R.string.source_open_action))
                        }
                    }
                    IconButton(onClick = { showPlayground = true }) {
                        Icon(Icons.Default.EditNote, stringResource(R.string.playground_open_action))
                    }
                },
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
                        onEditTags = { showTagEditor = true },
                        onDeleteTags = { confirmDeleteTags = true },
                    )
                }
                NavigationBar {
                    Destination.entries.forEach { item ->
                        NavigationBarItem(
                            selected = destination == item,
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(item.ordinal) }
                            },
                            icon = { Icon(item.icon, null) },
                            label = { Text(stringResource(item.labelRes)) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (destination == Destination.SNIPPETS) SnippetActionBar(
                sortMode = state.settings.snippetSortMode,
                onSearch = { showSnippetSearch = true },
                onSortModeChange = viewModel::setSnippetSort,
                onCreate = { creating = true },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().padding(padding),
            beyondViewportPageCount = 1,
        ) { page ->
            when (Destination.entries[page]) {
                Destination.SNIPPETS -> SnippetList(
                    state = state,
                    viewModel = viewModel,
                    serviceEnabled = serviceEnabled,
                    openSettings = onOpenAccessibilitySettings,
                    needsRestrictedSettings = needsRestrictedSettings,
                    showSearch = showSnippetSearch,
                    onHideSearch = { showSnippetSearch = false },
                    selectedIds = selectedSnippetIds,
                    onSelectedIdsChange = { selectedSnippetIds = it },
                    snackbarHostState = snackbarHostState,
                    onEdit = { match ->
                        if (match.canEditVisually && match.runsOnAndroid) {
                            editing = match
                        } else {
                            openSource(match.sourceFile, match.sourceMatchIndex)
                        }
                    },
                )
                Destination.CLIPBOARD -> ClipboardScreen(
                    entries = state.clipboardEntries,
                    enabled = state.settings.clipboardHistoryEnabled,
                    onToggleEnabled = viewModel::setClipboardHistoryEnabled,
                    onTogglePin = viewModel::setClipboardPinned,
                    onDelete = viewModel::deleteClipboard,
                    onClearUnpinned = { viewModel.clearClipboard(keepPinned = true) },
                )
                Destination.ACTIONS -> ActionCatalogScreen(
                    enabledIds = state.enabledActionIds,
                    shortcutOverrides = state.actionShortcutOverrides,
                    onSetEnabled = viewModel::setActionEnabled,
                    onSetAllEnabled = viewModel::setAllActionsEnabled,
                    onSetShortcut = viewModel::setActionShortcut,
                    onResetShortcut = viewModel::resetActionShortcut,
                )
                Destination.PLUGINS -> PluginsScreen(
                    plugins = plugins,
                    safeMode = safeMode,
                    stats = viewModel.stats(),
                    statisticsEnabled = state.settings.statisticsEnabled,
                    captureTargets = captureTargets,
                    recipes = viewModel.recipes,
                    catalogEntries = viewModel.catalogEntries,
                    snackbarHostState = snackbarHostState,
                    onSetSafeMode = viewModel::setSafeMode,
                    onSetPluginEnabled = { id, enabled ->
                        viewModel.setPluginEnabled(id, enabled).onFailure { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Failed") }
                        }
                    },
                    onGrantExternalConsent = { id, caps ->
                        viewModel.grantExternalPluginConsent(id, caps).onFailure { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Consent failed") }
                        }
                    },
                    onRevokeExternalConsent = viewModel::revokeExternalPluginConsent,
                    onInstallPackBytes = { bytes ->
                        viewModel.installDeclarativePluginPack(bytes) { res ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    res.fold(
                                        onSuccess = { "Installed pack ${it.descriptor.name}" },
                                        onFailure = { it.message ?: "Plugin pack install failed" },
                                    ),
                                )
                            }
                        }
                    },
                    onUninstallPack = viewModel::uninstallDeclarativePluginPack,
                    onInstallRecipe = { recipe ->
                        viewModel.installRecipe(recipe) { res ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    res.fold(
                                        onSuccess = { "Installed ${it.imported} snippets from ${recipe.title}" },
                                        onFailure = { it.message ?: "Recipe install failed" },
                                    ),
                                )
                            }
                        }
                    },
                    onRefreshPlugins = viewModel::refreshPlugins,
                    onToggleStatisticsEnabled = viewModel::setStatisticsEnabled,
                    onResetStatistics = viewModel::resetStatistics,
                    onSaveCaptureTargetUri = { targetId, treeUri ->
                        viewModel.saveCaptureTargets(
                            captureTargets.map { if (it.id == targetId) it.copy(treeUri = treeUri) else it },
                        )
                    },
                )
                Destination.SETTINGS -> SettingsScreen(
                    state = state,
                    serviceEnabled = serviceEnabled,
                    backgroundAllowed = backgroundAllowed,
                    canUndoLastImport = canUndoLastImport,
                    workspaceState = workspaceState,
                    viewModel = viewModel,
                    snackbarHostState = snackbarHostState,
                    openAccessibility = onOpenAccessibilitySettings,
                    openBackgroundSettings = onOpenBackgroundSettings,
                    onExportJson = onExportJson,
                    onExportCsv = onExportCsv,
                    onExportEspanso = onExportEspanso,
                    onImport = onImport,
                    onChooseEspansoFolder = onChooseEspansoFolder,
                    onOpenAbout = { showAbout = true },
                    onOpenSnippetSource = { openSource() },
                    onOpenPlayground = { showPlayground = true },
                )
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${selectedVisibleIds.size} snippets?") },
        text = { Text("This cannot be undone.") },
        confirmButton = {
            Button(onClick = {
                viewModel.delete(selectedVisibleIds)
                confirmDelete = false
                exitSelection()
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
    if (confirmDeleteTags) AlertDialog(
        onDismissRequest = { confirmDeleteTags = false },
        title = { Text("Delete tags from ${selectedVisibleIds.size} snippets?") },
        text = { Text("The snippets will remain; only their tags will be removed.") },
        confirmButton = {
            TextButton(onClick = {
                viewModel.clearTags(selectedVisibleIds)
                confirmDeleteTags = false
                exitSelection()
            }) { Text("Delete tags") }
        },
        dismissButton = { TextButton(onClick = { confirmDeleteTags = false }) { Text("Cancel") } },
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
    if (showAbout) AboutExpandaSheet(onDismiss = { showAbout = false })

    if (!state.settings.backgroundSetupAcknowledged) BackgroundSetupDialog(
        backgroundAllowed = backgroundAllowed,
        onOpenSettings = onOpenBackgroundSettings,
        onConfigured = viewModel::acknowledgeBackgroundSetup,
    ) else if (showDisclosure) AccessibilityDisclosure(
        needsRestrictedSettings = needsRestrictedSettings,
        onDismiss = { disclosureOverride = false },
        onAccept = {
            viewModel.acceptConsent()
            disclosureOverride = false
            onOpenAccessibilitySettings()
        },
    )
}

@Composable
private fun ExpandaAppTitle(section: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.clickable(onClick = onClick).padding(end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.width(34.dp).height(34.dp),
            shape = RoundedCornerShape(10.dp),
            color = Color.White,
            shadowElevation = 2.dp,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_app_panda),
                contentDescription = "Expanda",
                modifier = Modifier.padding(4.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text("Expanda", fontWeight = FontWeight.Bold)
        Text("  ·  $section", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SnippetList(
    state: MainUiState,
    viewModel: MainViewModel,
    serviceEnabled: Boolean,
    openSettings: () -> Unit,
    needsRestrictedSettings: Boolean,
    showSearch: Boolean,
    onHideSearch: () -> Unit,
    selectedIds: Set<Long>?,
    onSelectedIdsChange: (Set<Long>?) -> Unit,
    snackbarHostState: SnackbarHostState,
    onEdit: (TextMatch) -> Unit,
) {
    val visibleIds = state.visibleMatches.map(TextMatch::id).toSet()
    val selectionMode = selectedIds != null
    val selectedVisibleIds = selectedIds.orEmpty() intersect visibleIds
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val sourceFiles by viewModel.sourceFiles.collectAsState()
    // Presence is decided by the dedicated `_examples.yml` source file, which is
    // created only by installExampleSnippets and never touched by the visual UI.
    val exampleSnippetsPresent = sourceFiles.any { it.relativePath == ExampleSnippets.EXAMPLES_FILE }
    var examplesInFlight by remember { mutableStateOf(false) }
    val installExamples: () -> Unit = {
        if (!examplesInFlight) {
            examplesInFlight = true
            viewModel.installExampleSnippets { result ->
                examplesInFlight = false
                result.onFailure { error ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            error.message ?: "Could not add example snippets",
                        )
                    }
                }
            }
        }
    }
    val removeExamples: () -> Unit = {
        if (!examplesInFlight) {
            examplesInFlight = true
            viewModel.removeExampleSnippets { result ->
                examplesInFlight = false
                result.onFailure { error ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            error.message ?: "Could not remove example snippets",
                        )
                    }
                }
            }
        }
    }
    LaunchedEffect(showSearch) {
        if (showSearch) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    LaunchedEffect(state.tags, state.selectedTag) {
        val selectedTag = state.selectedTag ?: return@LaunchedEffect
        if (state.tags.none { it.equals(selectedTag, ignoreCase = true) }) viewModel.selectTag(null)
    }

    Column(Modifier.fillMaxSize()) {
        if (!serviceEnabled) Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Expansion service is off", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (needsRestrictedSettings) {
                            "Enable Expanda in Accessibility settings. If the toggle stays greyed out, " +
                                "your phone may require Allow restricted settings in App info (⋮ menu)."
                        } else {
                            "Enable it in Android Accessibility settings."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Button(onClick = openSettings) {
                    Text("Enable")
                }
            }
        }
        if (showSearch) {
            OutlinedTextField(
                value = state.search,
                onValueChange = viewModel::setSearch,
                modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(searchFocusRequester),
                placeholder = { Text("Search snippets") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    IconButton(onClick = {
                        viewModel.setSearch("")
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        onHideSearch()
                    }) {
                        Icon(Icons.Default.Close, "Close search")
                    }
                },
                singleLine = true,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = state.selectedTag == null,
                    onClick = { viewModel.selectTag(null) },
                    label = { Text("All") },
                )
            }
            items(state.tags) { tag ->
                FilterChip(
                    selected = state.selectedTag?.equals(tag, ignoreCase = true) == true,
                    onClick = { viewModel.selectTag(tag) },
                    label = { Text(tag) },
                )
            }
        }
        if (!state.matchesLoaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (state.visibleMatches.isEmpty()) {
            EmptyState(
                hasSnippets = state.matches.isNotEmpty(),
                inFlight = examplesInFlight,
                examplesPresent = exampleSnippetsPresent,
                onAddExamples = installExamples,
                onRemoveExamples = removeExamples,
            )
        } else LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
            items(state.visibleMatches, key = TextMatch::id) { match ->
                SnippetRow(
                    match = match,
                    viewModel = viewModel,
                    selectionMode = selectionMode,
                    selected = match.id in selectedVisibleIds,
                    onClick = {
                        if (selectionMode) {
                            val current = selectedIds.orEmpty()
                            onSelectedIdsChange(
                                if (match.id in current) current - match.id else current + match.id,
                            )
                        } else onEdit(match)
                    },
                    onLongClick = {
                        onSelectedIdsChange(selectedIds.orEmpty() + match.id)
                    },
                )
                HorizontalDivider()
            }
            item {
                ExampleSnippetsToggleButton(
                    compact = true,
                    inFlight = examplesInFlight,
                    examplesPresent = exampleSnippetsPresent,
                    onAdd = installExamples,
                    onRemove = removeExamples,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }

}

@Composable
private fun SnippetRow(
    match: TextMatch,
    viewModel: MainViewModel,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                match.label.ifBlank { match.trigger },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },

        overlineContent = if (match.label.isNotBlank()) {
            {
                Text(
                    match.trigger,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                )
            }
        } else {
            null
        },

        supportingContent = {
            Column {
                Text(
                    match.replace,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (match.compatibilityWarnings.isNotEmpty()) {
                    Text(
                        "⚠ ${match.compatibilityWarnings.first()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!match.runsOnAndroid || !match.canEditVisually) {
                    Text(
                        when {
                            !match.runsOnAndroid -> "Desktop only · kept inactive on Android"
                            else -> "Source editing required"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (match.tags.isNotEmpty()) {
                    Text(
                        match.tags.sortedWith(String.CASE_INSENSITIVE_ORDER).joinToString("  ") { "#$it" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        leadingContent = if (selectionMode) ({ Checkbox(checked = selected, onCheckedChange = null) }) else null,
        trailingContent = {
            Switch(
                checked = match.enabled && match.runsOnAndroid,
                onCheckedChange = { viewModel.setSnippetEnabled(match.id, it) },
                enabled = match.runsOnAndroid,
            )
        },
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
    )
}

@Composable
private fun EmptyState(
    hasSnippets: Boolean,
    inFlight: Boolean,
    examplesPresent: Boolean,
    onAddExamples: () -> Unit,
    onRemoveExamples: () -> Unit,
) =
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Default.TextFields, null)
        Text(if (hasSnippets) "No matching snippets" else "No snippets yet", style = MaterialTheme.typography.titleMedium)
        Text(
            if (hasSnippets) "Try another search or tag."
            else "Create your own snippet, or start with ready-made examples.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!hasSnippets) {
            ExampleSnippetsToggleButton(
                compact = false,
                inFlight = inFlight,
                examplesPresent = examplesPresent,
                onAdd = onAddExamples,
                onRemove = onRemoveExamples,
            )
        }
    }
}

@Composable
private fun ExampleSnippetsToggleButton(
    compact: Boolean,
    inFlight: Boolean,
    examplesPresent: Boolean,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onClick = if (examplesPresent) onRemove else onAdd
    if (compact) {
        OutlinedButton(
            onClick = onClick,
            enabled = !inFlight,
            modifier = modifier,
        ) {
            ExampleSnippetsToggleContent(inFlight, examplesPresent, compact = true)
        }
    } else {
        Button(
            onClick = onClick,
            enabled = !inFlight,
            modifier = modifier,
        ) {
            ExampleSnippetsToggleContent(inFlight, examplesPresent, compact = false)
        }
    }
}

@Composable
private fun ExampleSnippetsToggleContent(inFlight: Boolean, examplesPresent: Boolean, compact: Boolean) {
    if (inFlight) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = if (compact) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary,
        )
    } else {
        Text(if (examplesPresent) "Remove example snippets" else "Add example snippets")
    }
}

@Composable
private fun SettingsScreen(
    state: MainUiState,
    serviceEnabled: Boolean,
    backgroundAllowed: Boolean,
    canUndoLastImport: Boolean,
    workspaceState: SourceWorkspaceState,
    viewModel: MainViewModel,
    snackbarHostState: SnackbarHostState,
    openAccessibility: () -> Unit,
    openBackgroundSettings: () -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onExportEspanso: () -> Unit,
    onImport: () -> Unit,
    onChooseEspansoFolder: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenSnippetSource: () -> Unit,
    onOpenPlayground: () -> Unit,
) {
    var showGlobalAppPicker by remember { mutableStateOf(false) }
    var showTriggerEditor by remember { mutableStateOf(false) }
    var confirmClearClipboard by remember { mutableStateOf(false) }
    var confirmResetStatistics by remember { mutableStateOf(false) }
    var confirmResetAll by remember { mutableStateOf(false) }
    var diagnosticsCopied by remember { mutableStateOf(false) }
    var folderStatus by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val capabilities = remember(serviceEnabled, backgroundAllowed, state.settings) {
        DeviceCapabilityInspector.inspect(context)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn {
        item { SettingsSectionHeader(Icons.Default.Settings, "General") }
        item {
            ListItem(
                headlineContent = { Text("About Expanda") },
                supportingContent = { Text("Project, source code and contact links") },
                leadingContent = { Icon(Icons.Default.Info, null) },
                modifier = Modifier.selectable(false, onClick = onOpenAbout),
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Learn Expanda") },
                leadingContent = { Icon(Icons.Default.AutoAwesome, null) },
                supportingContent = { Text("Reopen the interactive introduction") },
                modifier = Modifier.selectable(false, onClick = viewModel::showTutorial),
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.playground_title)) },
                leadingContent = { Icon(Icons.Default.EditNote, null) },
                supportingContent = { Text(stringResource(R.string.settings_playground_subtitle)) },
                modifier = Modifier.selectable(false, onClick = onOpenPlayground),
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Text expansion") },
                leadingContent = { Icon(Icons.Default.Lightbulb, null) },
                supportingContent = { Text(if (serviceEnabled) "Accessibility service enabled" else "Service disabled") },
                trailingContent = { Switch(state.settings.expansionEnabled, viewModel::setExpansionEnabled) },
            )
        }
        item { ListItem(leadingContent = { Icon(Icons.Default.Accessibility, null) }, headlineContent = { Text("Accessibility service") }, modifier = Modifier.selectable(false, onClick = openAccessibility)) }
        item {
            ListItem(
                headlineContent = { Text("Run reliably in background") },
                leadingContent = { Icon(Icons.Default.BatteryStd, null) },
                supportingContent = {
                    Text(
                        if (backgroundAllowed) "Battery optimization exemption granted"
                        else if (BuildConfig.ALLOW_DIRECT_BATTERY_EXEMPTION) "Open battery settings and choose No restrictions for Expanda"
                        else "Allow unrestricted battery usage in Android App info",
                    )
                },
                trailingContent = { Text(if (backgroundAllowed) "Ready" else "Required") },
                modifier = Modifier.selectable(false, onClick = openBackgroundSettings),
            )
        }
        item {
            ListItem(
                headlineContent = { Text(if (state.settings.isPaused) "Resume now" else "Pause for one hour") },
                leadingContent = { Icon(Icons.Default.PauseCircle, null) },
                modifier = Modifier.selectable(false) {
                    if (state.settings.isPaused) viewModel.resume() else viewModel.pauseFor(60 * 60 * 1000L)
                }
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Excluded apps") },
                leadingContent = { Icon(Icons.Default.Apps, null) },
                supportingContent = {
                    Text(
                        if (state.settings.globallyExcludedPackages.isEmpty()) "Expanda is available in every app"
                        else "${state.settings.globallyExcludedPackages.size} apps excluded globally",
                    )
                },
                modifier = Modifier.clickable { showGlobalAppPicker = true },
            )
        }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.PhoneAndroid, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            stringResource(R.string.settings_capabilities_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        "${capabilities.manufacturer} · Android API ${capabilities.apiLevel} · ${capabilities.distributionFlavor.uppercase()} build",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        buildString {
                            append("Accessibility IME (API 34+): ")
                            append(if (capabilities.supportsAccessibilityIme) "Supported" else "Not available (<34)")
                            append(" · Helper IME: ")
                            append(
                                when {
                                    capabilities.helperImeSelected -> "Active"
                                    capabilities.helperImeEnabled -> "Enabled"
                                    else -> "Off"
                                },
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        capabilities.oemGuidanceSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item { HorizontalDivider() }
        item { SettingsSectionHeader(Icons.Default.Tune, "Interaction") }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_triggers_title)) },
                leadingContent = { Icon(Icons.Default.Keyboard, null) },
                supportingContent = {
                    Text(
                        "Search (#15): ${state.settings.searchTrigger.ifBlank { "Off" }} · " +
                            "Command palette: ${state.settings.commandPaletteTrigger.ifBlank { "Off" }}",
                    )
                },
                modifier = Modifier.clickable { showTriggerEditor = true },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Clipboard history") },
                leadingContent = { Icon(Icons.Default.ContentPaste, null) },
                supportingContent = { Text("Save copied text for clipboard snippets in other apps") },
                trailingContent = { Switch(state.settings.clipboardHistoryEnabled, viewModel::setClipboardHistoryEnabled) },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Haptic feedback") },
                leadingContent = { Icon(Icons.Default.Vibration, null) },
                trailingContent = { Switch(state.settings.hapticFeedback, viewModel::setHapticFeedback) },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Compatibility paste fallback") },
                leadingContent = { Icon(Icons.Default.Build, null) },
                supportingContent = { Text("For editors that reject direct replacement. Temporarily uses and restores the clipboard.") },
                trailingContent = { Switch(state.settings.pasteFallbackEnabled, viewModel::setPasteFallbackEnabled) },
            )
        }
        item {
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
            )
        }
        item { HorizontalDivider() }
        item { SettingsSectionHeader(Icons.Default.Palette, "Appearance") }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    CompactChoiceSetting(
                        icon = Icons.Default.Palette,
                        title = "Color scheme",
                        options = ColorSchemeMode.entries,
                        selected = state.settings.colorSchemeMode,
                        label = ColorSchemeMode::label,
                        onSelected = viewModel::setColorScheme,
                    )
                    if (state.settings.colorSchemeMode == ColorSchemeMode.CUSTOM) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Text(
                                "Custom Material color",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ColorPickerWheel(state.settings.customColor, viewModel::setCustomColor)
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    TextScaleSetting(
                        value = state.settings.textScale,
                        onValueChanged = viewModel::setTextScale,
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    CompactChoiceSetting(
                        icon = Icons.Default.DarkMode,
                        title = "Theme mode",
                        options = ThemeMode.entries,
                        selected = state.settings.themeMode,
                        label = ThemeMode::label,
                        onSelected = viewModel::setTheme,
                    )
                }
            }
        }
        item { HorizontalDivider() }
        item { SettingsSectionHeader(Icons.Default.ImportExport, "Import & export") }
        if (workspaceState.permissionLost) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Text(
                                stringResource(R.string.settings_folder_permission_lost),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        workspaceState.issue?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                        Button(onClick = onChooseEspansoFolder) {
                            Text(stringResource(R.string.settings_relink_folder))
                        }
                    }
                }
            }
        }
        if (canUndoLastImport) {
            item {
                ListItem(
                    leadingContent = { Icon(Icons.Default.History, null) },
                    headlineContent = { Text(stringResource(R.string.settings_undo_import_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_undo_import_subtitle)) },
                    modifier = Modifier.clickable {
                        viewModel.undoLastImport { res ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    res.fold(
                                        onSuccess = { "Restored $it matches from previous snapshot" },
                                        onFailure = { "Undo failed: ${it.message}" },
                                    ),
                                )
                            }
                        }
                    },
                )
            }
        }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ImportExport, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Espanso", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Plain-text Espanso .yml files. Keep them in Expanda, or link a folder to sync with desktop.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onImport, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Upload, null)
                            Text("  Import")
                        }
                        OutlinedButton(onClick = onExportEspanso, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Download, null)
                            Text("  Export")
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(R.string.settings_strict_espanso_title), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(R.string.settings_strict_espanso_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(state.settings.strictEspansoExport, viewModel::setStrictEspansoExport)
                    }
                    OutlinedButton(
                        onClick = onChooseEspansoFolder,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Folder, null)
                        Text(
                            if (state.settings.espansoFolderUri == null) "  Link match folder"
                            else "  Change match folder",
                        )
                    }
                    if (state.settings.espansoFolderUri != null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    folderStatus = "Syncing…"
                                    viewModel.syncEspansoFolder { result ->
                                        folderStatus = result.fold(
                                            onSuccess = { "Synced ${it.imported} matches" },
                                            onFailure = { "Sync failed: ${it.message}" },
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Sync, null)
                                Text("  Sync now")
                            }
                            TextButton(
                                onClick = {
                                    viewModel.unlinkEspansoFolder()
                                    folderStatus = "Folder unlinked; its files were not deleted."
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.LinkOff, null)
                                Text("  Unlink")
                            }
                        }
                    }
                    folderStatus?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(
                        onClick = onOpenSnippetSource,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Code, null)
                        Text("  Open Espanso source files")
                    }
                }
            }
        }
        item {
            Text(
                "Expanda backup",
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Full app backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Restores snippets, variables, settings, exclusions and actions. Clipboard contents and device permissions are not included.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onImport, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Upload, null)
                            Text("  Restore")
                        }
                        Button(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Download, null)
                            Text("  Back up")
                        }
                    }
                }
            }
        }
        item {
            Text(
                "CSV",
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { ListItem(leadingContent = { Icon(Icons.Default.Upload, null) }, headlineContent = { Text("Import snippets from CSV") }, modifier = Modifier.selectable(false, onClick = onImport)) }
        item { ListItem(leadingContent = { Icon(Icons.Default.Download, null) }, headlineContent = { Text("Export snippets as CSV") }, modifier = Modifier.selectable(false, onClick = onExportCsv)) }
        item { HorizontalDivider() }
        item { SettingsSectionHeader(Icons.Default.Security, "Privacy & data") }
        item {
            ListItem(
                leadingContent = { Icon(Icons.Default.Security, null) },
                headlineContent = { Text("Privacy") },
                supportingContent = { Text("All snippets stay on this device. Password fields are ignored. No analytics or network access.") },
            )
        }
        item {
            ListItem(
                leadingContent = { Icon(Icons.Default.ContentPaste, null) },
                headlineContent = { Text("Clear clipboard history") },
                supportingContent = { Text("${state.clipboardEntries.size} saved entries") },
                modifier = Modifier.clickable(enabled = state.clipboardEntries.isNotEmpty()) {
                    confirmClearClipboard = true
                },
            )
        }
        item {
            val stats = viewModel.stats()
            ListItem(
                leadingContent = { Icon(Icons.Default.QueryStats, null) },
                headlineContent = { Text("Reset usage statistics") },
                supportingContent = { Text("Clears ${stats.totalExpansions} expansion counts and local usage records") },
                modifier = Modifier.clickable(enabled = stats.totalExpansions > 0) {
                    confirmResetStatistics = true
                },
            )
        }
        item {
            ListItem(
                leadingContent = { Icon(Icons.Default.Info, null) },
                headlineContent = { Text(if (diagnosticsCopied) "Diagnostics copied" else "Copy diagnostics") },
                supportingContent = { Text("Version and device state only; no text, clipboard or app names") },
                modifier = Modifier.clickable {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(
                        ClipData.newPlainText("Expanda diagnostics", viewModel.diagnostics(serviceEnabled, backgroundAllowed)),
                    )
                    diagnosticsCopied = true
                },
            )
        }
        item {
            ListItem(
                leadingContent = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                headlineContent = { Text("Reset Expanda", color = MaterialTheme.colorScheme.error) },
                supportingContent = { Text("Delete local data and return to the first-run tutorial") },
                modifier = Modifier.clickable { confirmResetAll = true },
            )
        }
        }

        if (showTriggerEditor) {
            var draftSearch by remember(state.settings.searchTrigger) { mutableStateOf(state.settings.searchTrigger) }
            var draftPalette by remember(state.settings.commandPaletteTrigger) {
                mutableStateOf(state.settings.commandPaletteTrigger)
            }
            AlertDialog(
                onDismissRequest = { showTriggerEditor = false },
                title = { Text(stringResource(R.string.settings_triggers_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = draftSearch,
                            onValueChange = { draftSearch = it },
                            label = { Text(stringResource(R.string.settings_search_trigger_label)) },
                            placeholder = { Text(".search") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = draftPalette,
                            onValueChange = { draftPalette = it },
                            label = { Text(stringResource(R.string.settings_palette_trigger_label)) },
                            placeholder = { Text(";;") },
                            singleLine = true,
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        viewModel.setSearchTrigger(draftSearch.trim())
                        viewModel.setCommandPaletteTrigger(draftPalette.trim())
                        showTriggerEditor = false
                    }) { Text("Save") }
                },
                dismissButton = {
                    TextButton(onClick = { showTriggerEditor = false }) { Text("Cancel") }
                },
            )
        }

        if (showGlobalAppPicker) AppExclusionPicker(
            title = "Exclude Expanda from apps",
            selectedPackages = state.settings.globallyExcludedPackages,
            onDismiss = { showGlobalAppPicker = false },
            onSave = {
                viewModel.setGloballyExcludedPackages(it)
                showGlobalAppPicker = false
            },
        )
        if (confirmClearClipboard) ConfirmationDialog(
            title = "Clear clipboard history?",
            text = "All locally saved clipboard entries will be deleted.",
            confirmLabel = "Clear",
            destructive = true,
            onDismiss = { confirmClearClipboard = false },
            onConfirm = {
                viewModel.clearClipboard(keepPinned = false)
                confirmClearClipboard = false
            },
        )
        if (confirmResetStatistics) ConfirmationDialog(
            title = "Reset usage statistics?",
            text = "Expansion counters and local usage records will return to zero.",
            confirmLabel = "Reset",
            destructive = true,
            onDismiss = { confirmResetStatistics = false },
            onConfirm = {
                viewModel.resetStatistics()
                confirmResetStatistics = false
            },
        )
        if (confirmResetAll) ConfirmationDialog(
            title = "Reset Expanda?",
            text = "Snippets, variables, settings, actions, statistics and clipboard history will be deleted. Default examples and the tutorial will return.",
            confirmLabel = "Reset everything",
            destructive = true,
            onDismiss = { confirmResetAll = false },
            onConfirm = {
                confirmResetAll = false
                viewModel.resetAllData()
            },
        )
    }
}

@Composable
private fun ConfirmationDialog(
    title: String,
    text: String,
    confirmLabel: String,
    destructive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsSectionHeader(icon: ImageVector, title: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun <T> CompactChoiceSetting(
    icon: ImageVector,
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelected: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleSmall)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(options) { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelected(option) },
                    label = { Text(label(option)) },
                )
            }
        }
    }
}

@Composable
private fun TextScaleSetting(value: Float, onValueChanged: (Float) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Default.FormatSize, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Text size", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${(draft * 100).roundToInt()}%", color = MaterialTheme.colorScheme.primary)
            TextButton(
                onClick = {
                    draft = SettingsRepository.DEFAULT_TEXT_SCALE
                    onValueChanged(draft)
                },
                enabled = draft != SettingsRepository.DEFAULT_TEXT_SCALE,
            ) { Text("Reset") }
        }
        Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onValueChanged(draft) },
            valueRange = SettingsRepository.MIN_TEXT_SCALE..SettingsRepository.MAX_TEXT_SCALE,
            steps = 14,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Smaller", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Larger", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun ColorSchemeMode.label(): String = when (this) {
    ColorSchemeMode.WALLPAPER -> "Wallpaper"
    ColorSchemeMode.DEFAULT -> "Default"
    ColorSchemeMode.CUSTOM -> "Custom"
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "System"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
    ThemeMode.AMOLED -> "AMOLED"
}

@Composable
private fun ColorPickerWheel(selectedColor: Int, onColorSelected: (Int) -> Unit) {
    val hues = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
    val selected = Color(selectedColor)
    var wheelSize by remember { mutableStateOf(IntSize.Zero) }
    fun selectAt(position: Offset) {
        val center = Offset(wheelSize.width / 2f, wheelSize.height / 2f)
        val angle = ((Math.toDegrees(atan2(position.y - center.y, position.x - center.x).toDouble()) + 360.0) % 360.0).toFloat()
        onColorSelected(Color.hsv(angle, 0.78f, 0.92f).toArgb())
    }
    Canvas(
        Modifier.fillMaxWidth().height(220.dp)
            .onSizeChanged { wheelSize = it }
            .pointerInput(wheelSize) {
                detectTapGestures(onTap = ::selectAt)
            }
            .pointerInput(wheelSize) {
                detectDragGestures(
                    onDragStart = { selectAt(it) },
                    onDrag = { change, _ -> selectAt(change.position) },
                )
            },
    ) {
        val radius = min(size.width, size.height) / 2f - 24.dp.toPx()
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            brush = Brush.sweepGradient(hues),
            radius = radius,
            center = center,
            style = Stroke(width = 32.dp.toPx(), cap = StrokeCap.Round),
        )
        drawCircle(color = selected, radius = radius - 30.dp.toPx(), center = center)
        drawCircle(color = Color.White, radius = 13.dp.toPx(), center = center, style = Stroke(width = 3.dp.toPx()))
    }
}

@Composable
private fun BackgroundSetupDialog(
    backgroundAllowed: Boolean,
    onOpenSettings: () -> Unit,
    onConfigured: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Allow Expanda to run in background") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Android or the phone's battery saver may stop Expanda after it has been in the background. That can make expansion appear to fail intermittently.")
                Text("Open battery settings and set Expanda to No restrictions (or allow unrestricted background use).")
                Text(
                    if (backgroundAllowed) "Android battery optimization exemption: granted."
                    else "Android battery optimization exemption: not detected yet.",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        confirmButton = {
            Button(onClick = onOpenSettings) { Text("Open battery settings") }
        },
        dismissButton = {
            TextButton(onClick = onConfigured) { Text("I've configured it") }
        },
    )
}

@Composable
private fun AccessibilityDisclosure(
    needsRestrictedSettings: Boolean,
    onDismiss: () -> Unit,
    onAccept: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How text expansion works") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Expanda uses Android's Accessibility service to read changes in editable fields, detect shortcuts, and replace them with your snippets. Text is processed on-device and is never sent anywhere. Password fields are ignored. You can disable the service at any time in Android Settings.")
                if (needsRestrictedSettings && BuildConfig.SHOW_SIDELOAD_GUIDANCE) {
                    Text(
                        "This APK was installed outside Google Play. On some phones the Accessibility toggle stays greyed out until you allow restricted settings in App info (⋮ menu). Many installs work without that step — we'll open Accessibility settings next.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = { Button(onClick = onAccept) { Text("Continue") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}

@Composable
fun AccessibilitySetupHelpDialog(
    onOpenAppInfo: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onCantEnable: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Couldn't enable Accessibility?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "If Expanda's toggle is greyed out, open App info, tap the menu (⋮), and look for " +
                            "\"Allow restricted settings\".",
                    )
                    Text(
                        "That option does not appear on every phone, and many sideloaded installs work without it.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = onOpenAppInfo,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open App info") }
                    TextButton(
                        onClick = onOpenAccessibility,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open Accessibility again") }
                    TextButton(
                        onClick = onCantEnable,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("I don't have that option") }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Not now") }
        },
    )
}
