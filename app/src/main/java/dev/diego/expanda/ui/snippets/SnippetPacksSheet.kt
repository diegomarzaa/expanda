package dev.diego.expanda.ui.snippets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.diego.expanda.R
import dev.diego.expanda.data.packs.SnippetConflictChoice
import dev.diego.expanda.data.packs.SnippetPack
import dev.diego.expanda.data.packs.SnippetPackCatalogState
import dev.diego.expanda.data.packs.SnippetPackCategory
import dev.diego.expanda.data.packs.SnippetPackEntry

/**
 * Snippet packs as a full-screen page. Checkboxes select several packs for one "Add (N)" action,
 * a row opens the pack's YAML with its triggers highlighted, and removing deletes only the snippets
 * that came from the pack.
 */
@Composable
internal fun SnippetPacksSheet(
    catalog: SnippetPackCatalogState,
    yamlOf: (SnippetPack) -> String,
    conflictsOf: (List<SnippetPack>) -> List<String>,
    onInstall: (List<SnippetPack>, SnippetConflictChoice) -> Unit,
    onRemove: (SnippetPack) -> Unit,
    onRemoveLegacy: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    var opened by remember { mutableStateOf<SnippetPackEntry?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var conflict by remember { mutableStateOf<Pair<List<SnippetPack>, List<String>>?>(null) }

    // Asks only when the user has triggers outside these packs; otherwise adds new triggers directly.
    val requestInstall: (List<SnippetPack>) -> Unit = { packs ->
        val conflicts = conflictsOf(packs)
        if (conflicts.isEmpty()) onInstall(packs, SnippetConflictChoice.ADD_NEW_ONLY)
        else conflict = packs to conflicts
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler(enabled = opened != null) { opened = null }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            val current = opened
            if (current == null) {
                CatalogPage(
                    catalog = catalog,
                    selected = selected,
                    onSelectedChange = { selected = it },
                    onOpen = { opened = it },
                    onInstallSelected = {
                        requestInstall(catalog.entries.filter { it.pack.id in selected && !it.installed }.map { it.pack })
                    },
                    onRemoveLegacy = onRemoveLegacy,
                    onImport = onImport,
                    onClose = onDismiss,
                )
            } else {
                PackDetailPage(
                    entry = current,
                    yaml = yamlOf(current.pack),
                    targetName = catalog.captureTargetName,
                    onBack = { opened = null },
                    onInstall = { requestInstall(listOf(current.pack)) },
                    onRemove = {
                        onRemove(current.pack)
                        opened = null
                    },
                )
            }
            conflict?.let { (packs, conflicts) ->
                SnippetConflictDialog(
                    conflictingTriggers = conflicts,
                    onDismiss = { conflict = null },
                    onConfirm = { choice ->
                        conflict = null
                        onInstall(packs, choice)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogPage(
    catalog: SnippetPackCatalogState,
    selected: Set<String>,
    onSelectedChange: (Set<String>) -> Unit,
    onOpen: (SnippetPackEntry) -> Unit,
    onInstallSelected: () -> Unit,
    onRemoveLegacy: () -> Unit,
    onImport: () -> Unit,
    onClose: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.snp_packs_title),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, stringResource(R.string.ui_close))
                    }
                },
            )
        },
        bottomBar = {
            if (selected.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Button(
                        onClick = onInstallSelected,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    ) {
                        Text(stringResource(R.string.snp_pack_add_n, selected.size))
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
            if (catalog.legacyExamplesPresent) {
                item(key = "header_legacy") { CategoryHeader(stringResource(R.string.snp_cat_installed)) }
                item(key = "legacy_examples") {
                    ListItem(
                        headlineContent = {
                            Text(stringResource(R.string.snp_legacy_examples), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        leadingContent = { Icon(Icons.Default.TextFields, null, tint = MaterialTheme.colorScheme.primary) },
                        trailingContent = {
                            TextButton(onClick = onRemoveLegacy) { Text(stringResource(R.string.snp_pack_remove)) }
                        },
                    )
                }
            }
            SnippetPackCategory.entries.forEach { category ->
                val rows = catalog.entries.filter { it.pack.category == category }
                if (rows.isNotEmpty()) {
                    item(key = "header_${category.name}") { CategoryHeader(stringResource(categoryTitleRes(category))) }
                    items(rows, key = { it.pack.id }) { entry ->
                        PackRow(
                            entry = entry,
                            selected = entry.pack.id in selected,
                            onToggle = {
                                onSelectedChange(if (entry.pack.id in selected) selected - entry.pack.id else selected + entry.pack.id)
                            },
                            onOpen = { onOpen(entry) },
                        )
                    }
                }
            }
            if (catalog.entries.isEmpty() && !catalog.legacyExamplesPresent) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.snp_packs_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            item(key = "import") {
                OutlinedButton(
                    onClick = onImport,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) {
                    Icon(Icons.Default.FileOpen, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.snp_packs_import))
                }
            }
        }
    }
}

@Composable
private fun CategoryHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun PackRow(
    entry: SnippetPackEntry,
    selected: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
) {
    val title = stringResource(packTitleRes(entry.pack))
    val selectLabel = stringResource(R.string.snp_pack_select, title)
    val count = entry.snippetCount
    ListItem(
        headlineContent = {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                pluralStringResource(R.plurals.snp_packs_count, count, count),
                style = MaterialTheme.typography.bodySmall,
            )
        },
        leadingContent = {
            Icon(packIcon(entry.pack.icon), null, tint = MaterialTheme.colorScheme.primary)
        },
        trailingContent = {
            if (entry.installed) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.snp_pack_added),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggle() },
                    modifier = Modifier.semantics { contentDescription = selectLabel },
                )
            }
        },
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpen),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PackDetailPage(
    entry: SnippetPackEntry,
    yaml: String,
    targetName: String?,
    onBack: () -> Unit,
    onInstall: () -> Unit,
    onRemove: () -> Unit,
) {
    val title = stringResource(packTitleRes(entry.pack))
    val highlight = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        fontWeight = FontWeight.Bold,
    )
    val annotated = remember(yaml, entry.triggers) { highlightTriggers(yaml, entry.triggers, highlight) }
    val yamlLabel = stringResource(R.string.snp_pack_yaml_desc)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.snp_back))
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    when {
                        !entry.installed -> Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.ui_action_add))
                        }
                        entry.removable -> OutlinedButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.snp_pack_remove))
                        }
                        else -> FilledTonalButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Check, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.snp_pack_added))
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Text(
                stringResource(packDescriptionRes(entry.pack)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            if (entry.pack.requiresPluginId != null && targetName != null) {
                Text(
                    stringResource(R.string.snp_pack_target, targetName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 16.dp)
                    .semantics { contentDescription = yamlLabel },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Text(
                    annotated,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                )
            }
        }
    }
}

/** The YAML with every trigger occurrence highlighted, so the user sees what will be added. */
internal fun highlightTriggers(yaml: String, triggers: Collection<String>, style: SpanStyle): AnnotatedString =
    buildAnnotatedString {
        append(yaml)
        triggers.asSequence().filter(String::isNotEmpty).distinct().forEach { trigger ->
            Regex(Regex.escape(trigger) + "(?!\\w)").findAll(yaml).forEach { found ->
                addStyle(style, found.range.first, found.range.last + 1)
            }
        }
    }
