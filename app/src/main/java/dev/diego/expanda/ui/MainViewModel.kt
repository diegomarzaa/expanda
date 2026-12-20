package dev.diego.expanda.ui

import android.app.Application
import android.os.Build
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.diego.expanda.BuildConfig
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.data.AppSettings
import dev.diego.expanda.data.BackupCodec
import dev.diego.expanda.data.ClipboardEntry
import dev.diego.expanda.data.ColorSchemeMode
import dev.diego.expanda.data.CompatibilityIssue
import dev.diego.expanda.data.CsvCodec
import dev.diego.expanda.data.DashboardStats
import dev.diego.expanda.data.EspansoYamlCodec
import dev.diego.expanda.data.EspansoCompatibility
import dev.diego.expanda.data.EspansoFolderAccess
import dev.diego.expanda.data.EspansoLevel
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.QuickCaptureResult
import dev.diego.expanda.plugin.SavedNote
import dev.diego.expanda.data.EspansoSourceFile
import dev.diego.expanda.data.ImportConflictReport
import dev.diego.expanda.data.ImportConflictStrategy
import dev.diego.expanda.data.MatchTrigger
import dev.diego.expanda.data.OnboardingState
import dev.diego.expanda.data.OnboardingStatus
import dev.diego.expanda.data.shouldShowTutorial
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.SnippetSortMode
import dev.diego.expanda.data.ThemeMode
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.service.ExpansionAccessibilityService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.diego.expanda.data.sortedForDisplay

private data class ActionUiSettings(
    val enabledIds: Set<String>,
    val shortcutOverrides: Map<String, String>,
    val user: dev.diego.expanda.engine.UserActions,
    val options: Map<String, String>,
)

private data class SnippetFilters(val search: String = "", val tag: String? = null, val espanso: EspansoLevel? = null)

data class MainUiState(
    val matches: List<TextMatch> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val clipboardEntries: List<ClipboardEntry> = emptyList(),
    val enabledActionIds: Set<String> = emptySet(),
    val actionShortcutOverrides: Map<String, String> = emptyMap(),
    val userActions: dev.diego.expanda.engine.UserActions = dev.diego.expanda.engine.UserActions.EMPTY,
    val actionOptions: Map<String, String> = emptyMap(),
    val matchesLoaded: Boolean = false,
    val onboarding: OnboardingState = OnboardingState(),
    val search: String = "",
    val selectedTag: String? = null,
    val espansoFilter: EspansoLevel? = null,
) {
    val tags: List<String> get() = matches
        .flatMap { it.tags }
        .distinctBy(String::lowercase)
        .sortedWith(String.CASE_INSENSITIVE_ORDER)

    fun espansoLevel(match: TextMatch): EspansoLevel = EspansoCompatibility.check(match, settings.globalVariables).level

    val visibleMatches: List<TextMatch> get() = matches.filter { match ->
        (selectedTag == null || match.tags.any { it.equals(selectedTag, ignoreCase = true) }) &&
            (espansoFilter == null || espansoLevel(match) == espansoFilter) &&
            (search.isBlank() || (
                match.triggers.map(MatchTrigger::pattern) + match.label + match.replacements +
                    match.tags + match.searchTerms
                ).any { it.contains(search, ignoreCase = true) })
    }.sortedForDisplay(settings.snippetSortMode)
}

data class ImportSummary(
    val imported: Int,
    val issues: List<CompatibilityIssue> = emptyList(),
)

enum class ImportKind(val label: String) {
    FULL_BACKUP("Expanda full backup"),
    SNIPPET_BACKUP("Expanda snippet backup"),
    ESPANSO("Espanso YAML"),
    ESPANSO_FOLDER("Espanso match folder"),
    ESPANSO_HUB("Espanso Hub package"),
    TEXPAND("Texpand"),
    TYPING_HERO("Typing Hero"),
    CSV("CSV"),
    /** Several files picked at once; each one is in [PreparedImport.parts]. */
    MULTIPLE("Several files"),
}

data class PreparedImport(
    val kind: ImportKind,
    val matches: List<TextMatch>,
    val globalVariables: List<TemplateVariable> = emptyList(),
    val settings: AppSettings? = null,
    val actions: BackupCodec.ActionSnapshot? = null,
    val issues: List<CompatibilityIssue> = emptyList(),
    val sourceFiles: List<EspansoSourceFile> = emptyList(),
    val linkedFolderUri: String? = null,
    /** Only for a linked folder: copy the current files into it. */
    val bringFiles: Boolean = false,
    val sourceName: String = "imported",
    val counters: Map<String, Long> = emptyMap(),
    val plugins: BackupCodec.PluginSnapshot? = null,
    val images: Map<String, String> = emptyMap(),
    val parts: List<PreparedImport> = emptyList(),
) {
    val replacesExistingData: Boolean get() = kind == ImportKind.FULL_BACKUP
    val replacesSnippetLibrary: Boolean get() = replacesExistingData || kind == ImportKind.ESPANSO_FOLDER
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ExpandaApplication
    private val repository = app.matchRepository
    private val settingsRepository = app.settingsRepository
    private val clipboardRepository = app.clipboardRepository
    private val actionSettingsStore = app.actionSettingsStore
    private val onboardingStore = app.onboardingStore
    private val sourceRepository = app.espansoSourceRepository
    private val pluginRegistry = app.pluginRegistry
    val sourceFiles: StateFlow<List<EspansoSourceFile>> = sourceRepository.files
    val workspaceState: StateFlow<dev.diego.expanda.data.SourceWorkspaceState> = sourceRepository.workspace
    /** Registry states, with the switches that live in app settings (clipboard history, suggestions) applied. */
    val plugins: StateFlow<List<dev.diego.expanda.plugin.PluginRuntimeState>> = combine(
        pluginRegistry.plugins,
        settingsRepository.settings,
    ) { list, settings ->
        list.map { state ->
            when (state.descriptor.id) {
                dev.diego.expanda.plugin.BuiltInPlugins.CLIPBOARD_HISTORY -> state.withSwitch(settings.clipboardHistoryEnabled)
                dev.diego.expanda.plugin.BuiltInPlugins.SUGGESTIONS -> state.withSwitch(settings.suggestionEnabled)
                dev.diego.expanda.plugin.BuiltInPlugins.USAGE_STATS -> state.withSwitch(settings.statisticsEnabled)
                else -> state
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val safeMode: StateFlow<Boolean> = pluginRegistry.safeMode
    val captureTargets: StateFlow<List<dev.diego.expanda.plugin.CaptureTargetConfig>> = pluginRegistry.captureTargets
    private val snippetPackLibrary = dev.diego.expanda.data.packs.SnippetPackLibrary { path ->
        getApplication<Application>().assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
    /** Snippet packs for the Snippet packs screen: plugin availability, install state and legacy examples. */
    val snippetPackCatalog: StateFlow<dev.diego.expanda.data.packs.SnippetPackCatalogState> = combine(
        repository.matches,
        sourceFiles,
        plugins,
        captureTargets,
    ) { matches, files, pluginStates, targets ->
        dev.diego.expanda.data.packs.buildSnippetPackCatalogState(
            library = snippetPackLibrary,
            snippets = matches.map { match ->
                dev.diego.expanda.data.packs.OwnedTriggers(match.triggers.map { it.pattern }, match.sourceFile)
            },
            sourceFiles = files.map { it.relativePath },
            activePluginIds = pluginStates.filter { it.isActive }.map { it.descriptor.id }.toSet(),
            captureTargetName = targets.firstOrNull()?.name,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, dev.diego.expanda.data.packs.SnippetPackCatalogState())
    private val filters = kotlinx.coroutines.flow.MutableStateFlow(SnippetFilters())

    private val actionSettings = combine(
        actionSettingsStore.enabledIds,
        actionSettingsStore.shortcutOverrides,
        actionSettingsStore.userActions,
        actionSettingsStore.options,
    ) { enabledIds, shortcutOverrides, user, options -> ActionUiSettings(enabledIds, shortcutOverrides, user, options) }

    private val matchContent = combine(
        repository.matches,
        repository.isReady,
        onboardingStore.state,
    ) { matches, ready, onboarding -> Triple(matches, ready, onboarding) }

    val uiState: StateFlow<MainUiState> = combine(
        matchContent,
        settingsRepository.settings,
        clipboardRepository.entries,
        actionSettings,
        filters,
    ) { content, settings, clipboard, actions, (search, tag, espanso) ->
        MainUiState(
            matches = content.first,
            settings = settings,
            clipboardEntries = clipboard,
            enabledActionIds = actions.enabledIds,
            actionShortcutOverrides = actions.shortcutOverrides,
            userActions = actions.user,
            actionOptions = actions.options,
            matchesLoaded = content.second,
            onboarding = content.third,
            search = search,
            selectedTag = tag,
            espansoFilter = espanso,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    init {
        viewModelScope.launch {
            repository.isReady.filter { it }.first()
            val onboarding = onboardingStore.state.value
            val hasMatches = repository.matches.value.isNotEmpty()
            val upgradedFromPre03 = app.consumePendingTutorialAfterUpgrade()
            val showTutorial = shouldShowTutorial(onboarding, hasMatches, upgradedFromPre03)
            if (showTutorial) {
                onboardingStore.activate()
            } else if (onboarding.status == OnboardingStatus.UNINITIALIZED) {
                onboardingStore.skip()
            }
            if (!showTutorial &&
                !onboardingStore.state.value.workspaceReady &&
                hasMatches
            ) {
                onboardingStore.finishWorkspaceSetup()
            }
        }
    }

    fun setSearch(value: String) { filters.value = filters.value.copy(search = value) }
    fun selectTag(value: String?) { filters.value = filters.value.copy(tag = value) }
    fun setEspansoFilter(value: EspansoLevel?) { filters.value = filters.value.copy(espanso = value) }

    fun save(
        match: TextMatch,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) = viewModelScope.launch {
        runCatching { sourceRepository.saveMatch(match) }
            .onSuccess { onSuccess() }
            .onFailure { onError(it.message ?: "Could not save match") }
    }

    fun showTutorial() = viewModelScope.launch {
        onboardingStore.activate()
    }
    fun setTutorialStep(step: Int) = viewModelScope.launch { onboardingStore.setStep(step) }
    fun finishWorkspaceSetup() = viewModelScope.launch {
        runCatching { sourceRepository.ensureBaseFile() }
        onboardingStore.finishWorkspaceSetup()
    }
    fun completeTutorial() = viewModelScope.launch {
        onboardingStore.complete()
    }
    fun skipTutorial() = viewModelScope.launch {
        onboardingStore.skip()
    }

    /** Removes snippets from installs made before packs existed (`_examples.yml`). */
    fun removeExampleSnippets(onResult: (Result<Int>) -> Unit = {}) = viewModelScope.launch {
        val result = runCatching { sourceRepository.removeExampleSnippets().matches }
        onResult(result)
    }

    fun delete(id: Long) = viewModelScope.launch {
        runCatching {
            repository.matches.value.firstOrNull { it.id == id }?.let { sourceRepository.deleteMatch(it) }
        }
    }
    fun delete(ids: Set<Long>) = viewModelScope.launch {
        runCatching {
            repository.matches.value.filter { it.id in ids }
                .sortedByDescending { it.sourceMatchIndex ?: -1 }
                .forEach { sourceRepository.deleteMatch(it) }
        }
    }
    fun setEnabled(ids: Set<Long>, enabled: Boolean) = viewModelScope.launch {
        ids.forEach { repository.setEnabled(it, enabled) }
    }

    fun duplicate(ids: Set<Long>) = viewModelScope.launch {
        val selected = repository.matches.value.filter { it.id in ids }
        val used = repository.matches.value.mapTo(mutableSetOf()) { it.trigger.lowercase() }
        selected.forEach { match ->
            val trigger = uniqueTrigger(match.trigger, used)
            runCatching {
                sourceRepository.saveMatch(
                    match.copy(
                        id = 0,
                        triggers = match.triggers.mapIndexed { index, item ->
                            if (index == 0) item.copy(pattern = trigger) else item
                        },
                        usageCount = 0,
                        templateIndex = 0,
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                        sourceMatchIndex = null,
                    ),
                )
            }
            used += trigger.lowercase()
        }
    }

    fun setSnippetEnabled(id: Long, enabled: Boolean) = viewModelScope.launch { repository.setEnabled(id, enabled) }
    fun setExpansionEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.setEnabled(enabled) }
    fun acceptConsent() = viewModelScope.launch { settingsRepository.acceptConsent() }
    fun dismissRestrictedSettingsHint() = viewModelScope.launch {
        settingsRepository.dismissRestrictedSettingsHint()
    }
    fun acknowledgeBackgroundSetup() = viewModelScope.launch { settingsRepository.acknowledgeBackgroundSetup() }
    fun setTheme(theme: ThemeMode) = viewModelScope.launch { settingsRepository.setTheme(theme) }
    fun setColorScheme(mode: ColorSchemeMode) = viewModelScope.launch { settingsRepository.setColorScheme(mode) }
    fun setCustomColor(color: Int) = viewModelScope.launch { settingsRepository.setCustomColor(color) }
    fun setTextScale(scale: Float) = viewModelScope.launch { settingsRepository.setTextScale(scale) }
    fun setSnippetSort(mode: SnippetSortMode) = viewModelScope.launch { settingsRepository.setSnippetSort(mode) }
    fun setClipboardHistoryEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.setClipboardHistoryEnabled(enabled) }
    fun setStatisticsEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.setStatisticsEnabled(enabled) }
    fun setHapticFeedback(enabled: Boolean) = viewModelScope.launch { settingsRepository.setHapticFeedback(enabled) }
    fun setPasteFallbackEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.setPasteFallbackEnabled(enabled) }
    fun setUndoExpansionOnBackspace(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setUndoExpansionOnBackspace(enabled)
    }
    fun setSuggestionEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepository.setSuggestionEnabled(enabled) }
    fun setSuggestionShowActions(enabled: Boolean) = viewModelScope.launch { settingsRepository.setSuggestionShowActions(enabled) }
    fun setMatchFromBeginning(enabled: Boolean) = viewModelScope.launch { settingsRepository.setMatchFromBeginning(enabled) }
    fun setSuggestionCompactList(enabled: Boolean) = viewModelScope.launch { settingsRepository.setSuggestionCompactList(enabled) }
    fun setSuggestionMaxHeightDp(heightDp: Int) = viewModelScope.launch { settingsRepository.setSuggestionMaxHeightDp(heightDp) }
    fun setSuggestionWidthFraction(fraction: Float) = viewModelScope.launch {
        settingsRepository.setSuggestionWidthFraction(fraction)
    }
    fun setSuggestionResizeHandleEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setSuggestionResizeHandleEnabled(enabled)
    }
    fun setGloballyExcludedPackages(packages: Set<String>) = viewModelScope.launch {
        settingsRepository.setExcludedPackages(packages)
    }
    fun setSuggestionMinChars(minChars: Int) = viewModelScope.launch { settingsRepository.setSuggestionMinChars(minChars) }
    fun setSearchTrigger(trigger: String) = viewModelScope.launch { settingsRepository.setSearchTrigger(trigger) }
    fun setCommandPaletteTrigger(trigger: String) = viewModelScope.launch {
        settingsRepository.setCommandPaletteTrigger(trigger)
    }
    fun setStrictEspansoExport(strict: Boolean) = viewModelScope.launch {
        settingsRepository.setStrictEspansoExport(strict)
    }
    fun setGlobalVariables(variables: List<TemplateVariable>) = viewModelScope.launch {
        runCatching { sourceRepository.saveGlobalVariables(variables) }
    }
    fun setActionEnabled(id: String, enabled: Boolean) = actionSettingsStore.setEnabled(id, enabled)
    fun setAllActionsEnabled(enabled: Boolean) = actionSettingsStore.setAllEnabled(enabled)
    fun setActionShortcut(id: String, shortcut: String) = actionSettingsStore.setShortcut(id, shortcut)
    fun resetActionShortcut(id: String) = actionSettingsStore.resetShortcut(id)
    fun saveCustomReplacement(rule: dev.diego.expanda.engine.CustomReplacement) = actionSettingsStore.saveCustom(rule)
    fun saveUserScript(script: dev.diego.expanda.engine.UserScript) = actionSettingsStore.saveScript(script)
    fun saveActionChain(chain: dev.diego.expanda.engine.ActionChain) = actionSettingsStore.saveChain(chain)
    fun deleteUserAction(id: String) = actionSettingsStore.deleteUserAction(id)
    fun scriptsConsented(): Boolean = actionSettingsStore.scriptsConsented
    fun consentToScripts() { actionSettingsStore.scriptsConsented = true }

    /** The file "Share" sends: [ids] and the replacements and scripts their chains use. */
    fun shareActionsJson(ids: Collection<String>): String =
        actionSettingsStore.userActions.value.subset(ids).toShareJson().toString(2)

    private val mutablePendingActionImport = kotlinx.coroutines.flow.MutableStateFlow<dev.diego.expanda.engine.UserActions?>(null)
    /** A shared actions file waiting for the user to review and confirm it. */
    val pendingActionImport: StateFlow<dev.diego.expanda.engine.UserActions?> = mutablePendingActionImport

    /** Queues [text] for review when it is a shared actions file; false when it is something else. */
    fun offerActionImport(text: String): Boolean {
        if (!dev.diego.expanda.engine.UserActions.isShareFile(text)) return false
        mutablePendingActionImport.value = runCatching { dev.diego.expanda.engine.UserActions.fromShareJson(text) }
            .getOrNull() ?: return false
        return true
    }

    fun dismissActionImport() { mutablePendingActionImport.value = null }

    fun confirmActionImport(): dev.diego.expanda.engine.UserActions.MergeResult? {
        val incoming = mutablePendingActionImport.value ?: return null
        mutablePendingActionImport.value = null
        return importUserActions(incoming)
    }

    /** Adds the actions of a shared file; returns how many came in and how many were switched off. */
    fun importUserActions(incoming: dev.diego.expanda.engine.UserActions): dev.diego.expanda.engine.UserActions.MergeResult {
        val builtIn = dev.diego.expanda.engine.ActionEngine.definitions.map {
            actionSettingsStore.shortcutOverrides.value[it.id] ?: it.shortcut
        }
        val result = actionSettingsStore.userActions.value.merge(incoming, builtIn)
        actionSettingsStore.replaceUserActions(result.actions)
        if (incoming.scripts.isNotEmpty()) actionSettingsStore.scriptsConsented = true
        return result
    }
    fun setActionOption(key: String, value: String) = actionSettingsStore.setOption(key, value)
    fun resetActionOption(key: String) = actionSettingsStore.removeOption(key)
    fun pauseFor(durationMillis: Long) = viewModelScope.launch { settingsRepository.pauseFor(durationMillis) }
    fun resume() = viewModelScope.launch { settingsRepository.resume() }
    fun captureClipboard(text: String) = viewModelScope.launch { clipboardRepository.add(text) }
    fun deleteClipboard(id: Long) = viewModelScope.launch { clipboardRepository.delete(id) }
    fun clearClipboard(keepPinned: Boolean = true) = viewModelScope.launch {
        clipboardRepository.clear(keepPinned)
    }
    fun setClipboardPinned(id: Long, pinned: Boolean) = viewModelScope.launch {
        clipboardRepository.setPinned(id, pinned)
    }

    fun setNewSnippetCase(mode: dev.diego.expanda.data.CaseMode) =
        viewModelScope.launch { settingsRepository.setNewSnippetCase(mode) }

    /** [onResult] gets how many snippets changed and how many can only be edited from Source. */
    fun setCaseMode(ids: Set<Long>, mode: dev.diego.expanda.data.CaseMode, onResult: (Result<Pair<Int, Int>>) -> Unit) =
        viewModelScope.launch { onResult(runCatching { sourceRepository.updateOptions(ids) { it.withCase(mode) } }) }

    fun updateTags(ids: Set<Long>, add: Set<String>, remove: Set<String>) = viewModelScope.launch {
        repository.matches.value.filter { it.id in ids }.forEach { match ->
            val removed = match.tags.filterNot { current -> remove.any { it.equals(current, ignoreCase = true) } }
            val updated = match.copy(tags = (removed + add).map(String::trim).filter(String::isNotBlank).toSet())
            if (match.sourceFile != null && match.canEditVisually && match.runsOnAndroid) {
                runCatching { sourceRepository.saveMatch(updated) }
                    .onFailure { repository.save(updated) }
            } else {
                repository.save(updated)
            }
        }
    }

    fun clearTags(ids: Set<Long>) = viewModelScope.launch {
        repository.matches.value.filter { it.id in ids }.forEach { match ->
            if (match.tags.isNotEmpty()) {
                val updated = match.copy(tags = emptySet())
                if (match.sourceFile != null && match.canEditVisually && match.runsOnAndroid) {
                    runCatching { sourceRepository.saveMatch(updated) }
                        .onFailure { repository.save(updated) }
                } else {
                    repository.save(updated)
                }
            }
        }
    }

    fun stats(): DashboardStats = repository.stats()
    fun exportBackup(): String = BackupCodec.encode(
        matches = repository.matches.value,
        settings = settingsRepository.settings.value,
        actions = actionSettingsStore.snapshot(),
        sourceFiles = sourceRepository.files.value,
        plugins = pluginRegistry.exportSnapshot(),
        counters = repository.readCounters(),
        images = pluginRegistry.imageStore.exportBase64Map(
            repository.matches.value.mapNotNull { it.imagePath }.toSet(),
        ),
    )
    fun exportCsv(): String = CsvCodec.encode(repository.matches.value)
    fun exportEspanso(strictEspanso: Boolean = settingsRepository.settings.value.strictEspansoExport) =
        sourceRepository.exportAll(strictEspanso)
    fun exportEspansoFile(file: EspansoSourceFile): String = sourceRepository.exportFile(file)

    fun applySnippetSource(
        document: EspansoSourceFile,
        onResult: (Result<Int>) -> Unit,
    ) = viewModelScope.launch {
        val result = runCatching {
            sourceRepository.replaceSource(document).matches
        }
        onResult(result)
    }

    fun createSnippetSourceFile(
        relativePath: String,
        onResult: (Result<Int>) -> Unit,
    ) = viewModelScope.launch {
        val result = runCatching {
            sourceRepository.createSourceFile(relativePath).matches
        }
        onResult(result)
    }

    fun prepareImport(data: String, sourceName: String = "import.yml"): Result<PreparedImport> =
        prepareImportBytes(data.toByteArray(Charsets.UTF_8), sourceName)

    fun prepareImportBytes(bytes: ByteArray, sourceName: String = "import.yml"): Result<PreparedImport> = runCatching {
        val lowerName = sourceName.lowercase(java.util.Locale.ROOT)
        if (lowerName.endsWith(".zip") ||
            (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte())
        ) {
            val external = dev.diego.expanda.data.ExternalImporters.importBytes(sourceName, bytes)
            val kind = when (external.format) {
                dev.diego.expanda.data.ExternalImportFormat.TEXPAND -> ImportKind.TEXPAND
                dev.diego.expanda.data.ExternalImportFormat.TYPING_HERO -> ImportKind.TYPING_HERO
                dev.diego.expanda.data.ExternalImportFormat.ESPANSO_HUB -> ImportKind.ESPANSO_HUB
            }
            return@runCatching PreparedImport(
                kind = kind,
                matches = external.matches,
                globalVariables = external.globalVariables,
                issues = external.warnings.map {
                    CompatibilityIssue(dev.diego.expanda.data.CompatibilitySeverity.WARNING, sourceName, it)
                },
                sourceFiles = external.sourceFiles,
                sourceName = sourceName,
            )
        }
        val normalized = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val trimmed = normalized.trimStart()
        when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> {
                if (trimmed.startsWith("{") && runCatching {
                        org.json.JSONObject(trimmed).optString("format") == "expanda-backup"
                    }.getOrDefault(false)
                ) {
                    val decoded = BackupCodec.decodeWithGlobals(normalized)
                    PreparedImport(
                        kind = if (decoded.isFullBackup) ImportKind.FULL_BACKUP else ImportKind.SNIPPET_BACKUP,
                        matches = decoded.matches,
                        globalVariables = decoded.globalVariables,
                        settings = decoded.settings,
                        actions = decoded.actions,
                        sourceFiles = decoded.sourceFiles,
                        sourceName = sourceName,
                        counters = decoded.counters,
                        plugins = decoded.plugins,
                        images = decoded.images,
                    )
                } else {
                    val external = dev.diego.expanda.data.ExternalImporters.importBytes(sourceName, bytes)
                    PreparedImport(
                        kind = if (external.format == dev.diego.expanda.data.ExternalImportFormat.TYPING_HERO) {
                            ImportKind.TYPING_HERO
                        } else {
                            ImportKind.TEXPAND
                        },
                        matches = external.matches,
                        issues = external.warnings.map {
                            CompatibilityIssue(dev.diego.expanda.data.CompatibilitySeverity.WARNING, sourceName, it)
                        },
                        sourceName = sourceName,
                    )
                }
            }
            Regex("(?m)^\\s*(matches|global_vars|imports)\\s*:").containsMatchIn(normalized) -> {
                val yamlName = sourceName.takeIf {
                    it.endsWith(".yml", true) || it.endsWith(".yaml", true)
                } ?: "import.yml"
                val decoded = EspansoYamlCodec.decode(normalized, yamlName)
                PreparedImport(
                    kind = ImportKind.ESPANSO,
                    matches = decoded.matches,
                    globalVariables = decoded.globalVariables,
                    issues = decoded.issues,
                    sourceFiles = listOf(EspansoSourceFile(yamlName, normalized)),
                    sourceName = yamlName,
                )
            }
            else -> runCatching {
                PreparedImport(ImportKind.CSV, CsvCodec.decode(normalized), sourceName = sourceName)
            }.getOrElse {
                val external = dev.diego.expanda.data.ExternalImporters.importBytes(sourceName, bytes)
                PreparedImport(
                    kind = if (external.format == dev.diego.expanda.data.ExternalImportFormat.TYPING_HERO) {
                        ImportKind.TYPING_HERO
                    } else {
                        ImportKind.TEXPAND
                    },
                    matches = external.matches,
                    issues = external.warnings.map {
                        CompatibilityIssue(dev.diego.expanda.data.CompatibilitySeverity.WARNING, sourceName, it)
                    },
                    sourceName = sourceName,
                )
            }
        }
    }

    suspend fun prepareEspansoFolder(uri: Uri): Result<PreparedImport> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceFiles = EspansoFolderAccess.read(getApplication(), uri)
            val decoded = sourceRepository.inspectFiles(sourceFiles)
            PreparedImport(
                kind = ImportKind.ESPANSO_FOLDER,
                matches = decoded.matches,
                globalVariables = decoded.globalVariables,
                issues = decoded.issues,
                sourceFiles = sourceFiles,
                linkedFolderUri = uri.toString(),
                sourceName = "espanso-folder",
            )
        }
    }

    val canUndoLastImport: StateFlow<Boolean> = sourceRepository.canUndoLastImport

    fun analyzeConflicts(prepared: PreparedImport): ImportConflictReport =
        sourceRepository.analyzeImportConflicts(prepared.matches, prepared.issues)

    private var previousFullBackupSettings: AppSettings? = null
    private var previousFullBackupActions: BackupCodec.ActionSnapshot? = null

    /**
     * Joins several prepared files into one review. Backups and linked folders replace the
     * whole library, so they can only be imported on their own.
     */
    fun combineImports(parts: List<PreparedImport>): PreparedImport {
        require(parts.isNotEmpty()) { "No snippets to import" }
        if (parts.size == 1) return parts.single()
        require(parts.none { it.replacesSnippetLibrary }) {
            getApplication<Application>().getString(dev.diego.expanda.R.string.ui_import_backup_alone)
        }
        return PreparedImport(
            kind = ImportKind.MULTIPLE,
            matches = parts.flatMap { it.matches },
            globalVariables = parts.flatMap { it.globalVariables }.distinctBy(TemplateVariable::name),
            issues = parts.flatMap { it.issues },
            sourceName = "${parts.size} files",
            parts = parts,
        )
    }

    fun applyImport(
        prepared: PreparedImport,
        conflictStrategy: ImportConflictStrategy = ImportConflictStrategy.OVERWRITE_EXISTING,
        onResult: (Result<ImportSummary>) -> Unit,
    ) = viewModelScope.launch {
        val result = runCatching {
            if (prepared.kind == ImportKind.MULTIPLE) {
                previousFullBackupSettings = null
                previousFullBackupActions = null
                // One undo point for the whole batch: undo returns to the library before it.
                sourceRepository.recordUndoSnapshot(prepared.sourceName)
                var count = 0
                val issues = mutableListOf<CompatibilityIssue>()
                prepared.parts.forEach { part ->
                    val summary = importPart(part, conflictStrategy, recordUndo = false)
                    count += summary.imported
                    issues += summary.issues
                }
                ImportSummary(count, issues)
            } else if (prepared.replacesExistingData) {
                previousFullBackupSettings = settingsRepository.settings.value
                previousFullBackupActions = actionSettingsStore.snapshot()
                sourceRepository.recordUndoSnapshot(prepared.sourceName)
                if (prepared.sourceFiles.isEmpty()) sourceRepository.reset()
                else sourceRepository.restoreFiles(prepared.sourceFiles)
                repository.replace(prepared.matches)
                if (prepared.counters.isNotEmpty()) repository.replaceCounters(prepared.counters)
                val restoredSettings = requireNotNull(prepared.settings).copy(
                    globalVariables = prepared.globalVariables,
                )
                settingsRepository.restore(restoredSettings)
                actionSettingsStore.restore(requireNotNull(prepared.actions))
                prepared.plugins?.let { pluginRegistry.restoreSnapshot(it) }
                if (prepared.images.isNotEmpty()) {
                    pluginRegistry.imageStore.importBase64Map(prepared.images)
                }
                if (prepared.sourceFiles.isEmpty()) sourceRepository.initialize()
                else sourceRepository.reconcileSources()
                ImportSummary(prepared.matches.size, prepared.issues)
            } else if (prepared.kind == ImportKind.ESPANSO_FOLDER) {
                previousFullBackupSettings = null
                previousFullBackupActions = null
                val linked = sourceRepository.linkFolder(
                    Uri.parse(requireNotNull(prepared.linkedFolderUri)),
                    prepared.sourceFiles,
                    prepared.bringFiles,
                )
                ImportSummary(linked.matches, linked.issues)
            } else {
                previousFullBackupSettings = null
                previousFullBackupActions = null
                importPart(prepared, conflictStrategy, recordUndo = true)
            }
        }
        onResult(result)
    }

    /** Adds one file's snippets to the library (YAML files keep their own source file). */
    private suspend fun importPart(
        prepared: PreparedImport,
        conflictStrategy: ImportConflictStrategy,
        recordUndo: Boolean,
    ): ImportSummary =
        if (prepared.sourceFiles.isNotEmpty() &&
            (prepared.kind == ImportKind.ESPANSO || prepared.kind == ImportKind.ESPANSO_HUB)
        ) {
            val imported = sourceRepository.importFiles(
                incoming = prepared.sourceFiles,
                replaceAll = false,
                conflictStrategy = conflictStrategy,
                sourceName = prepared.sourceName,
                recordUndo = recordUndo,
            )
            ImportSummary(imported.matches, prepared.issues + imported.issues)
        } else {
            if (prepared.globalVariables.isNotEmpty()) {
                val mergedGlobals = (settingsRepository.settings.value.globalVariables + prepared.globalVariables)
                    .distinctBy(TemplateVariable::name)
                runCatching { sourceRepository.saveGlobalVariables(mergedGlobals) }
                settingsRepository.setGlobalVariables(mergedGlobals)
            }
            val imported = sourceRepository.importMatchesAsSourceFile(
                incoming = prepared.matches,
                baseName = prepared.sourceName,
                conflictStrategy = conflictStrategy,
                recordUndo = recordUndo,
            )
            ImportSummary(prepared.matches.size, prepared.issues + imported.issues)
        }

    fun undoLastImport(onResult: (Result<Int>) -> Unit = {}) = viewModelScope.launch {
        val result = runCatching {
            val restored = sourceRepository.undoLastImport()
            previousFullBackupSettings?.let { settingsRepository.restore(it) }
            previousFullBackupActions?.let { actionSettingsStore.restore(it) }
            previousFullBackupSettings = null
            previousFullBackupActions = null
            restored.matches
        }
        onResult(result)
    }

    fun syncEspansoFolder(onResult: (Result<ImportSummary>) -> Unit) = viewModelScope.launch {
        onResult(runCatching {
            sourceRepository.syncLinkedFolder().let { ImportSummary(it.matches, it.issues) }
        })
    }

    fun refreshEspansoFolderSilently() = viewModelScope.launch {
        if (settingsRepository.settings.value.espansoFolderUri != null) {
            runCatching { sourceRepository.syncLinkedFolder() }
        }
    }

    fun unlinkEspansoFolder() = viewModelScope.launch { sourceRepository.unlinkFolder() }

    fun setSafeMode(enabled: Boolean) = pluginRegistry.setSafeMode(enabled)
    fun setPluginEnabled(id: String, enabled: Boolean) = runCatching {
        when (id) {
            dev.diego.expanda.plugin.BuiltInPlugins.CLIPBOARD_HISTORY -> setClipboardHistoryEnabled(enabled)
            dev.diego.expanda.plugin.BuiltInPlugins.SUGGESTIONS -> setSuggestionEnabled(enabled)
            dev.diego.expanda.plugin.BuiltInPlugins.USAGE_STATS -> setStatisticsEnabled(enabled)
            // Text actions have no switch; each action is toggled from the plugin's own screen.
            dev.diego.expanda.plugin.BuiltInPlugins.TEXT_ACTIONS -> Unit
            else -> pluginRegistry.setPluginEnabled(id, enabled)
        }
        Unit
    }
    fun grantExternalPluginConsent(
        id: String,
        caps: Set<dev.diego.expanda.plugin.PluginCapability>,
    ) = runCatching { pluginRegistry.grantExternalConsent(id, caps) }
    fun revokeExternalPluginConsent(id: String) = pluginRegistry.revokeExternalConsent(id)
    fun refreshPlugins() = pluginRegistry.refresh()

    fun installDeclarativePluginPack(
        bytes: ByteArray,
        onResult: (Result<dev.diego.expanda.plugin.LoadedDeclarativePack>) -> Unit,
    ) = viewModelScope.launch {
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val loaded = pluginRegistry.installDeclarativePack(bytes)
                if (loaded.sourceFiles.isNotEmpty()) {
                    sourceRepository.importFiles(
                        incoming = loaded.sourceFiles,
                        replaceAll = false,
                        sourceName = loaded.descriptor.name,
                    )
                }
                loaded
            }
        }
        onResult(res)
    }

    fun uninstallDeclarativePluginPack(id: String) = pluginRegistry.uninstallDeclarativePack(id)

    /** Snippet pack YAML as it will be written, with the capture destination applied. */
    fun snippetPackYaml(pack: dev.diego.expanda.data.packs.SnippetPack): String =
        snippetPackLibrary.yaml(pack, captureDestinationFor(pack))

    /** Triggers that a pack would reuse from snippets outside that pack. */
    fun snippetPackConflicts(packs: List<dev.diego.expanda.data.packs.SnippetPack>): List<String> =
        packs.flatMap { pack ->
            val outside = repository.matches.value
                .filter { it.sourceFile != pack.sourcePath }
                .flatMap { match -> match.triggers.map { it.pattern } }
            dev.diego.expanda.data.packs.SnippetPackPlanner
                .plan(snippetPackLibrary.summary(pack).triggers, outside).conflictingTriggers
        }.distinctBy(dev.diego.expanda.data.packs.SnippetPackPlanner::normalize)

    /** Writes each pack to its own source file and reports how many snippets were imported. */
    fun installSnippetPacks(
        packs: List<dev.diego.expanda.data.packs.SnippetPack>,
        choice: dev.diego.expanda.data.packs.SnippetConflictChoice,
        onResult: (Result<Int>) -> Unit,
    ) = viewModelScope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                packs.sumOf { pack ->
                    val yaml = snippetPackLibrary.yaml(pack, captureDestinationFor(pack))
                    EspansoYamlCodec.decode(yaml, pack.id, importsResolved = true)
                    sourceRepository.importFiles(
                        incoming = listOf(EspansoSourceFile(pack.sourcePath, yaml)),
                        replaceAll = false,
                        conflictStrategy = dev.diego.expanda.data.packs.SnippetPackPlanner.strategyFor(choice),
                        sourceName = pack.id,
                    ).matches
                }
            }
        }
        onResult(result)
    }

    /** Deletes the snippets that came from [pack]. Snippets the user copied elsewhere are kept. */
    fun removeSnippetPack(
        pack: dev.diego.expanda.data.packs.SnippetPack,
        onResult: (Result<Int>) -> Unit,
    ) = viewModelScope.launch {
        val owned = repository.matches.value
            .filter { it.sourceFile == pack.sourcePath }
            .sortedByDescending { it.sourceMatchIndex ?: -1 }
        val result = runCatching {
            // Highest index first, so the remaining indexes in the same file stay valid.
            withContext(Dispatchers.IO) { owned.forEach { sourceRepository.deleteMatch(it) } }
            owned.size
        }
        onResult(result)
    }

    /** Imports the Espanso YAML files of a declarative `.zip` without installing it as a plugin. */
    /** Installs a declarative snippet pack .zip; snippets whose trigger already exists are skipped. */
    suspend fun installSnippetPackZip(bytes: ByteArray): Int = withContext(Dispatchers.IO) {
        val files = dev.diego.expanda.plugin.DeclarativePluginLoader(getApplication()).readSnippetFiles(bytes)
        sourceRepository.importFiles(
            incoming = files,
            replaceAll = false,
            conflictStrategy = ImportConflictStrategy.SKIP_EXISTING,
            sourceName = "pack.zip",
        ).matches
    }

    fun importSnippetPackZip(bytes: ByteArray, onResult: (Result<Int>) -> Unit) = viewModelScope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val files = dev.diego.expanda.plugin.DeclarativePluginLoader(getApplication())
                    .readSnippetFiles(bytes)
                sourceRepository.importFiles(
                    incoming = files,
                    replaceAll = false,
                    conflictStrategy = ImportConflictStrategy.SKIP_EXISTING,
                    sourceName = "pack.zip",
                ).matches
            }
        }
        onResult(result)
    }

    private fun captureDestinationFor(pack: dev.diego.expanda.data.packs.SnippetPack): String? =
        if (pack.requiresPluginId == null) null else captureTargets.value.firstOrNull()?.id

    fun saveCaptureTargets(targets: List<dev.diego.expanda.plugin.CaptureTargetConfig>) =
        pluginRegistry.saveCaptureTargets(targets)

    // ── Quick notes ─────────────────────────────────────────────────────

    val recentNotes: StateFlow<List<SavedNote>> = pluginRegistry.quickCapture.recentNotes

    val noteMenus: StateFlow<dev.diego.expanda.plugin.NoteMenus> = pluginRegistry.noteMenus

    fun setNoteMenus(menus: dev.diego.expanda.plugin.NoteMenus) = pluginRegistry.setNoteMenus(menus)

    fun retryNote(note: SavedNote, target: CaptureTargetConfig, onResult: (Result<QuickCaptureResult>) -> Unit) =
        viewModelScope.launch { onResult(withContext(Dispatchers.IO) { pluginRegistry.quickCapture.retry(note, target) }) }

    fun undoNote(note: SavedNote, onResult: (Result<Unit>) -> Unit) =
        viewModelScope.launch { onResult(withContext(Dispatchers.IO) { pluginRegistry.quickCapture.undo(note) }) }

    fun forgetNote(note: SavedNote) =
        viewModelScope.launch(Dispatchers.IO) { pluginRegistry.quickCapture.forget(note) }

    fun clearRecentNotes() {
        viewModelScope.launch(Dispatchers.IO) { pluginRegistry.quickCapture.clearSavedFromRecent() }
    }

    /** Opens the file in another app; [onResult] gets false when it is gone or no app can show it. */
    fun openNote(note: SavedNote, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        onResult(withContext(Dispatchers.IO) { pluginRegistry.quickCapture.open(note) })
    }

    suspend fun internalNoteFiles(): List<java.io.File> =
        withContext(Dispatchers.IO) { pluginRegistry.quickCapture.listInternalNotes() }

    fun internalNotePath(file: java.io.File): String = pluginRegistry.quickCapture.internalPath(file)

    fun internalNoteFile(note: SavedNote): java.io.File? = pluginRegistry.quickCapture.internalFile(note)

    fun saveImageSnippetPng(fileNameHint: String, bytes: ByteArray): Result<String> =
        pluginRegistry.imageStore.savePng(fileNameHint, bytes)

    fun resetStatistics() = viewModelScope.launch { repository.resetStatistics() }

    fun resetAllData(onComplete: () -> Unit = {}) = viewModelScope.launch {
        runCatching {
            sourceRepository.reset()
            repository.replace(emptyList())
            repository.replaceCounters(emptyMap())
            clipboardRepository.clear(keepPinned = false)
            settingsRepository.reset()
            actionSettingsStore.reset()
            pluginRegistry.reset()
            sourceRepository.initialize()
            onboardingStore.restart()
        }
        onComplete()
    }

    fun diagnostics(serviceEnabled: Boolean, backgroundAllowed: Boolean): String = buildString {
        appendLine("Expanda diagnostics")
        appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) [${BuildConfig.DISTRIBUTION_FLAVOR}]")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Accessibility service: ${if (serviceEnabled) "enabled" else "disabled"}")
        appendLine("Accessibility connection: ${if (ExpansionAccessibilityService.isConnected.value) "connected" else "disconnected"}")
        appendLine("Background access: ${if (backgroundAllowed) "allowed" else "not allowed"}")
        appendLine("Matches: ${repository.matches.value.size}")
        appendLine("Global variables: ${settingsRepository.settings.value.globalVariables.size}")
        appendLine("Enabled actions: ${actionSettingsStore.enabledIds.value.size}")
        appendLine("Active plugins: ${pluginRegistry.plugins.value.count { it.isActive }} (Safe Mode: ${pluginRegistry.safeMode.value})")
        appendLine("Suggestion overlay: ${if (settingsRepository.settings.value.suggestionEnabled) "enabled" else "disabled"}")
        append("No snippet text, clipboard content or package names included.")
    }

}

private fun uniqueTrigger(base: String, used: Set<String>): String {
    val normalized = used.map(String::lowercase).toHashSet()
    var candidate = "$base-copy"
    var number = 2
    while (candidate.lowercase() in normalized) {
        candidate = "$base-copy-$number"
        number++
    }
    return candidate
}

private fun dev.diego.expanda.plugin.PluginRuntimeState.withSwitch(on: Boolean) = when (healthStatus) {
    // Safe Mode keeps its isolation; the switch cannot bring the module back.
    dev.diego.expanda.plugin.PluginHealthStatus.ISOLATED_SAFE_MODE -> copy(enabled = false)
    else -> copy(
        enabled = on,
        healthStatus = if (on) {
            dev.diego.expanda.plugin.PluginHealthStatus.HEALTHY
        } else {
            dev.diego.expanda.plugin.PluginHealthStatus.DISABLED
        },
    )
}
