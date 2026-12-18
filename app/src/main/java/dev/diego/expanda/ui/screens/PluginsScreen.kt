package dev.diego.expanda.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.DashboardStats
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.PluginCapability
import dev.diego.expanda.plugin.PluginHealthStatus
import dev.diego.expanda.plugin.PluginRuntimeState
import dev.diego.expanda.plugin.PluginSource
import dev.diego.expanda.plugin.RecipeGallery
import dev.diego.expanda.plugin.RecipePack
import dev.diego.expanda.plugin.RemoteCatalogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PluginsScreen(
    plugins: List<PluginRuntimeState>,
    safeMode: Boolean,
    stats: DashboardStats,
    statisticsEnabled: Boolean,
    captureTargets: List<CaptureTargetConfig>,
    recipes: List<RecipePack>,
    catalogEntries: List<RemoteCatalogEntry>,
    snackbarHostState: SnackbarHostState,
    onSetSafeMode: (Boolean) -> Unit,
    onSetPluginEnabled: (String, Boolean) -> Unit,
    onGrantExternalConsent: (String, Set<PluginCapability>) -> Unit,
    onRevokeExternalConsent: (String) -> Unit,
    onInstallPackBytes: (ByteArray) -> Unit,
    onUninstallPack: (String) -> Unit,
    onInstallRecipe: (RecipePack) -> Unit,
    onRefreshPlugins: () -> Unit,
    onToggleStatisticsEnabled: (Boolean) -> Unit,
    onResetStatistics: () -> Unit,
    onSaveCaptureTargetUri: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var consentDialogTarget by remember { mutableStateOf<PluginRuntimeState?>(null) }
    var selectedRecipePreview by remember { mutableStateOf<RecipePack?>(null) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes != null) {
                onInstallPackBytes(bytes)
            } else {
                snackbarHostState.showSnackbar("Could not read selected plugin .zip file")
            }
        }
    }

    val captureFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            captureTargets.firstOrNull()?.let { target ->
                onSaveCaptureTargetUri(target.id, uri.toString())
            }
        }
    }

    val builtIns = plugins.filter { it.descriptor.source == PluginSource.BUILTIN }
    val packs = plugins.filter { it.descriptor.source == PluginSource.DECLARATIVE_PACK }
    val externals = plugins.filter { it.descriptor.source == PluginSource.EXTERNAL_APK }
    val usageStatsActive = plugins.firstOrNull { it.descriptor.id == BuiltInPlugins.USAGE_STATS }?.isActive == true
    val helperImeActive = plugins.firstOrNull { it.descriptor.id == BuiltInPlugins.HELPER_IME }?.isActive == true
    val quickCaptureActive = plugins.firstOrNull { it.descriptor.id == BuiltInPlugins.QUICK_CAPTURE }?.isActive == true

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (safeMode) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                ),
            ) {
                ListItem(
                    headlineContent = {
                        Text(stringResource(R.string.plugins_safe_mode_title), fontWeight = FontWeight.SemiBold)
                    },
                    supportingContent = {
                        Text(stringResource(R.string.plugins_safe_mode_desc))
                    },
                    leadingContent = { Icon(Icons.Default.Shield, null) },
                    trailingContent = { Switch(checked = safeMode, onCheckedChange = onSetSafeMode) },
                )
            }
        }

        if (usageStatsActive) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.QueryStats, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.plugins_stats_module_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            "${stats.totalExpansions} expansions · ${stats.estimatedCharactersSaved} characters saved",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(checked = statisticsEnabled, onCheckedChange = onToggleStatisticsEnabled)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.plugins_stats_collect_toggle))
                            }
                            TextButton(onClick = onResetStatistics, enabled = stats.totalExpansions > 0) {
                                Text(stringResource(R.string.action_reset))
                            }
                        }
                    }
                }
            }
        }

        if (quickCaptureActive) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.plugins_quick_capture_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val linked = captureTargets.firstOrNull()?.treeUri
                        Text(
                            if (linked.isNullOrBlank()) stringResource(R.string.plugins_quick_capture_internal_hint)
                            else stringResource(R.string.plugins_quick_capture_linked_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = { captureFolderPicker.launch(null) }) {
                            Text(stringResource(R.string.plugins_quick_capture_pick_folder))
                        }
                    }
                }
            }
        }

        if (helperImeActive) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.plugins_helper_ime_title), fontWeight = FontWeight.SemiBold)
                            Text(
                                stringResource(R.string.plugins_helper_ime_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                        }) {
                            Icon(Icons.Default.Keyboard, null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_configure))
                        }
                    }
                }
            }
        }

        item {
            Text(
                stringResource(R.string.plugins_section_builtin),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        items(builtIns, key = { it.descriptor.id }) { state ->
            PluginStateCard(
                state = state,
                onToggle = { enabled -> onSetPluginEnabled(state.descriptor.id, enabled) },
            )
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.plugins_section_packs),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                AssistChip(
                    onClick = { zipPicker.launch(arrayOf("application/zip", "*/*")) },
                    label = { Text(stringResource(R.string.plugins_install_zip)) },
                    leadingIcon = { Icon(Icons.Default.Upload, null) },
                )
            }
        }
        if (packs.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.plugins_no_packs_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(packs, key = { it.descriptor.id }) { state ->
                PluginStateCard(
                    state = state,
                    onToggle = { enabled -> onSetPluginEnabled(state.descriptor.id, enabled) },
                    onUninstall = { onUninstallPack(state.descriptor.id) },
                )
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.plugins_section_external),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = onRefreshPlugins) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh plugins")
                }
            }
        }
        if (externals.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.plugins_no_external_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(externals, key = { it.descriptor.id }) { state ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ListItem(
                            headlineContent = { Text(state.descriptor.name, fontWeight = FontWeight.Medium) },
                            supportingContent = {
                                Text(
                                    buildString {
                                        append(state.descriptor.description)
                                        append("\nHealth: ${state.healthStatus.name}")
                                        state.lastError?.let { append(" · $it") }
                                    },
                                )
                            },
                            leadingContent = { Icon(Icons.Default.Extension, null) },
                            trailingContent = {
                                if (state.consentGranted) {
                                    Switch(
                                        checked = state.enabled,
                                        onCheckedChange = { onSetPluginEnabled(state.descriptor.id, it) },
                                    )
                                }
                            },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!state.consentGranted || state.healthStatus == PluginHealthStatus.SIGNATURE_MISMATCH) {
                                Button(onClick = { consentDialogTarget = state }) {
                                    Text(stringResource(R.string.plugins_review_approve))
                                }
                            } else {
                                OutlinedButton(onClick = { onRevokeExternalConsent(state.descriptor.id) }) {
                                    Text(stringResource(R.string.plugins_revoke))
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text(
                stringResource(R.string.recipes_gallery_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.recipes_gallery_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(recipes, key = { it.id }) { recipe ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(recipe.title, fontWeight = FontWeight.SemiBold)
                        Text(recipe.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            recipe.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row {
                        TextButton(onClick = { selectedRecipePreview = recipe }) {
                            Text(stringResource(R.string.action_preview))
                        }
                        Button(onClick = { onInstallRecipe(recipe) }) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_install))
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.plugins_catalog_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = { uriHandler.openUri(RecipeGallery.CATALOG_DOCS_URL) }) {
                    Text(stringResource(R.string.plugins_open_catalog_docs))
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.OpenInNew, null)
                }
            }
            Text(
                stringResource(R.string.plugins_catalog_offline_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(catalogEntries, key = { it.id }) { entry ->
            Card(Modifier.fillMaxWidth()) {
                ListItem(
                    headlineContent = { Text(entry.name) },
                    supportingContent = { Text("${entry.kind} · ${entry.description}") },
                    leadingContent = { Icon(Icons.Default.AutoAwesome, null) },
                    trailingContent = {
                        IconButton(onClick = { uriHandler.openUri(entry.docsUrl) }) {
                            Icon(Icons.Default.OpenInNew, contentDescription = "View docs")
                        }
                    },
                )
            }
        }
    }

    consentDialogTarget?.let { target ->
        var chosenCaps by remember(target) { mutableStateOf(target.descriptor.capabilities) }
        AlertDialog(
            onDismissRequest = { consentDialogTarget = null },
            icon = { Icon(Icons.Default.Security, null) },
            title = { Text("Approve ${target.descriptor.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Package: ${target.descriptor.packageName}")
                    Text(
                        "Cert SHA-256: ${target.descriptor.sha256Digest?.take(24)}…",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    target.descriptor.capabilities.forEach { cap ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = cap in chosenCaps,
                                onCheckedChange = { checked ->
                                    chosenCaps = if (checked) chosenCaps + cap else chosenCaps - cap
                                },
                            )
                            Column {
                                Text(cap.title, fontWeight = FontWeight.Medium)
                                Text(cap.riskNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = chosenCaps.isNotEmpty(),
                    onClick = {
                        onGrantExternalConsent(target.descriptor.id, chosenCaps)
                        consentDialogTarget = null
                    },
                ) { Text("Grant & Enable") }
            },
            dismissButton = {
                TextButton(onClick = { consentDialogTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    selectedRecipePreview?.let { recipe ->
        AlertDialog(
            onDismissRequest = { selectedRecipePreview = null },
            title = { Text(recipe.title) },
            text = {
                Text(recipe.yamlContent, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            },
            confirmButton = {
                Button(onClick = {
                    onInstallRecipe(recipe)
                    selectedRecipePreview = null
                }) { Text(stringResource(R.string.action_install)) }
            },
            dismissButton = {
                TextButton(onClick = { selectedRecipePreview = null }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}

@Composable
private fun PluginStateCard(
    state: PluginRuntimeState,
    onToggle: (Boolean) -> Unit,
    onUninstall: (() -> Unit)? = null,
) {
    Card(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.descriptor.name, fontWeight = FontWeight.Medium)
                    if (state.descriptor.isExperimental) {
                        Text(
                            "EXP",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            },
            supportingContent = {
                val note = when (state.healthStatus) {
                    PluginHealthStatus.ISOLATED_SAFE_MODE -> "${state.descriptor.description}\n(Paused by Safe Mode)"
                    else -> state.descriptor.description
                }
                Text(note)
            },
            leadingContent = { Icon(Icons.Default.Extension, null) },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onUninstall != null) {
                        IconButton(onClick = onUninstall) {
                            Icon(Icons.Default.Delete, contentDescription = "Uninstall pack")
                        }
                    }
                    Switch(checked = state.enabled, onCheckedChange = onToggle)
                }
            },
        )
    }
}
