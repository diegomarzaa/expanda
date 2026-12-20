package dev.diego.expanda.ui.snippets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.SnippetSortMode
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.packs.SnippetConflictChoice
import dev.diego.expanda.data.packs.SnippetPack
import dev.diego.expanda.service.ExpansionAccessibilityService
import dev.diego.expanda.ui.EspansoFilterDialog
import dev.diego.expanda.ui.MainUiState
import dev.diego.expanda.ui.MainViewModel
import dev.diego.expanda.ui.labelRes
import kotlinx.coroutines.launch

/**
 * Snippet tab: a compact search row (sort, packs menu), tag chips only when there are several tags,
 * then the list or an empty state. Snippet packs open from the empty state and the search menu.
 * The floating button is provided by the app scaffold.
 */
@Composable
fun SnippetListScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    serviceEnabled: Boolean,
    needsRestrictedSettings: Boolean,
    onOpenAccessibility: () -> Unit,
    selectedIds: Set<Long>?,
    onSelectedIdsChange: (Set<Long>?) -> Unit,
    snackbarHostState: SnackbarHostState,
    onEdit: (TextMatch) -> Unit,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    onOpenNotes: () -> Unit,
) {
    val visibleIds = state.visibleMatches.map(TextMatch::id).toSet()
    val selectionMode = selectedIds != null
    val selectedVisibleIds = selectedIds.orEmpty() intersect visibleIds
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val packCatalog by viewModel.snippetPackCatalog.collectAsState()
    val serviceConnected by ExpansionAccessibilityService.isConnected.collectAsState()
    var showPacks by rememberSaveable { mutableStateOf(false) }
    var showEspanso by rememberSaveable { mutableStateOf(false) }
    // The selection hint is shown at most once per session, until the user long-presses a snippet.
    var hintDismissed by rememberSaveable { mutableStateOf(false) }

    val installFailed = stringResource(R.string.snp_pack_failed)
    val removeFailed = stringResource(R.string.snp_pack_remove_failed)
    val showMessage: (String) -> Unit = { message ->
        scope.launch { snackbarHostState.showSnackbar(message) }
    }
    val onInstallPacks: (List<SnippetPack>, SnippetConflictChoice) -> Unit = { packs, choice ->
        showPacks = false
        viewModel.installSnippetPacks(packs, choice) { result ->
            showMessage(
                result.fold(
                    onSuccess = { added -> context.resources.getQuantityString(R.plurals.snp_packs_installed, added, added) },
                    onFailure = { error -> error.message ?: installFailed },
                ),
            )
        }
    }
    val onRemovePack: (SnippetPack) -> Unit = { pack ->
        viewModel.removeSnippetPack(pack) { result ->
            result.onFailure { error -> showMessage(error.message ?: removeFailed) }
        }
    }
    val onRemoveLegacy: () -> Unit = {
        viewModel.removeExampleSnippets { result ->
            result.onFailure { error -> showMessage(error.message ?: removeFailed) }
        }
    }
    LaunchedEffect(state.tags, state.selectedTag) {
        val selectedTag = state.selectedTag ?: return@LaunchedEffect
        if (state.tags.none { it.equals(selectedTag, ignoreCase = true) }) viewModel.selectTag(null)
    }

    Column(Modifier.fillMaxSize()) {
        if (!serviceEnabled || !serviceConnected) {
            ServiceOffBanner(needsRestrictedSettings, serviceEnabled, onOpenAccessibility)
        }

        SnippetSearchRow(
            search = state.search,
            onSearchChange = viewModel::setSearch,
            sortMode = state.settings.snippetSortMode,
            onSortChange = viewModel::setSnippetSort,
            onOpenPacks = { showPacks = true },
            onOpenNotes = onOpenNotes,
            onOpenEspanso = { showEspanso = true },
        )
        state.espansoFilter?.let { level ->
            FilterChip(
                selected = true,
                onClick = { viewModel.setEspansoFilter(null) },
                label = { Text(stringResource(level.labelRes())) },
                trailingIcon = { Icon(Icons.Default.Close, stringResource(R.string.esp_clear_filter), Modifier.size(18.dp)) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        if (state.tags.size >= 2) {
            LazyRow(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.tags) { tag ->
                    val selected = state.selectedTag?.equals(tag, ignoreCase = true) == true
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.selectTag(if (selected) null else tag) },
                        label = { Text(tag) },
                    )
                }
            }
        }

        when {
            !state.matchesLoaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.visibleMatches.isEmpty() -> SnippetEmptyState(
                hasSnippets = state.matches.isNotEmpty(),
                onCreate = onCreate,
                onImport = onImport,
                onOpenPacks = { showPacks = true },
            )
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                if (!selectionMode && !hintDismissed) item(key = "selection_hint") {
                    Text(
                        stringResource(R.string.ui_selection_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { hintDismissed = true }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(state.visibleMatches, key = TextMatch::id) { match ->
                    SnippetRow(
                        match = match,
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
                            hintDismissed = true
                            onSelectedIdsChange(selectedIds.orEmpty() + match.id)
                        },
                    )
                }
            }
        }
    }

    if (showEspanso) EspansoFilterDialog(
        matches = state.matches,
        levelOf = state::espansoLevel,
        selected = state.espansoFilter,
        onSelect = {
            viewModel.setEspansoFilter(it)
            showEspanso = false
        },
        onDismiss = { showEspanso = false },
    )

    if (showPacks) {
        SnippetPacksSheet(
            catalog = packCatalog,
            yamlOf = viewModel::snippetPackYaml,
            conflictsOf = viewModel::snippetPackConflicts,
            onInstall = onInstallPacks,
            onRemove = onRemovePack,
            onRemoveLegacy = onRemoveLegacy,
            onImport = onImport,
            onDismiss = { showPacks = false },
        )
    }
}

/** One line: the search field, the sort menu inside it, and a menu with the packs entry. */
@Composable
private fun SnippetSearchRow(
    search: String,
    onSearchChange: (String) -> Unit,
    sortMode: SnippetSortMode,
    onSortChange: (SnippetSortMode) -> Unit,
    onOpenPacks: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenEspanso: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dev.diego.expanda.ui.components.ExpandaSearchField(
            value = search,
            onValueChange = onSearchChange,
            placeholder = stringResource(R.string.ui_search_snippets),
            modifier = Modifier.weight(1f),
        ) {
            SnippetSortButton(mode = sortMode, onModeChange = onSortChange)
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.snp_more_options))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.snp_packs_entry)) },
                    onClick = {
                        menuOpen = false
                        onOpenPacks()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.plg_quick_capture_name)) },
                    onClick = {
                        menuOpen = false
                        onOpenNotes()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.esp_title)) },
                    onClick = {
                        menuOpen = false
                        onOpenEspanso()
                    },
                )
            }
        }
    }
}

@Composable
private fun ServiceOffBanner(
    needsRestrictedSettings: Boolean,
    disconnected: Boolean,
    onOpenAccessibility: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(
                    when {
                        disconnected -> R.string.ui_service_disconnected_body
                        needsRestrictedSettings -> R.string.snp_service_off_restricted
                        else -> R.string.ui_service_off_title
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (disconnected) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenAccessibility) {
                Text(stringResource(if (disconnected) R.string.nav_settings else R.string.ui_enable))
            }
        }
    }
}

@Composable
private fun SnippetRow(
    match: TextMatch,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val active = match.enabled && match.runsOnAndroid
    val name = match.label.ifBlank { match.trigger }
    val preview = match.replace.lineSequence().firstOrNull().orEmpty().trim()
    // With a name, the headline is the name and the trigger leads the second line; without a name
    // the trigger is already the headline, so the second line is just the preview.
    val supporting = buildAnnotatedString {
        if (match.label.isNotBlank()) {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(match.trigger) }
            if (preview.isNotEmpty()) append("  ·  ")
        }
        append(preview)
    }
    ListItem(
        headlineContent = {
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = if (supporting.text.isNotEmpty()) {
            {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else null,
        leadingContent = if (selectionMode) ({ Checkbox(checked = selected, onCheckedChange = null) }) else null,
        trailingContent = { StatusIcon(match) },
        modifier = Modifier
            .alpha(if (active) 1f else DISABLED_ALPHA)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    )
}

/** Small marks instead of extra text lines. Disabled snippets are dimmed and show a power icon. */
@Composable
private fun StatusIcon(match: TextMatch) {
    when {
        !match.enabled -> Icon(
            Icons.Default.PowerSettingsNew,
            stringResource(R.string.snp_status_off),
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        !match.runsOnAndroid -> Icon(
            Icons.Default.Info,
            stringResource(R.string.ui_status_desktop_only),
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        !match.canEditVisually -> Icon(
            Icons.Default.Info,
            stringResource(R.string.ui_status_source_edit),
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        match.compatibilityWarnings.isNotEmpty() -> Icon(
            Icons.Default.Warning,
            stringResource(R.string.ui_status_warning),
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.tertiary,
        )
        else -> Unit
    }
}

@Composable
private fun SnippetEmptyState(
    hasSnippets: Boolean,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    onOpenPacks: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        if (hasSnippets) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.ui_no_matches_title), style = MaterialTheme.typography.titleMedium)
            return@Column
        }
        Icon(Icons.Default.TextFields, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.ui_empty_title), style = MaterialTheme.typography.titleMedium)
        // One group: the primary action first, the two secondary actions attached below it.
        Column(
            Modifier.widthIn(max = 320.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_new_snippet))
            }
            OutlinedButton(onClick = onOpenPacks, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.snp_packs_title))
            }
            OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_empty_import))
            }
        }
    }
}

private const val DISABLED_ALPHA = 0.38f
