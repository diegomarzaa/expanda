package dev.diego.expanda.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import dev.diego.expanda.R
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.PluginCapability
import dev.diego.expanda.plugin.PluginCatalogEntry
import dev.diego.expanda.plugin.PluginCatalogStore
import dev.diego.expanda.plugin.PluginRuntimeState
import dev.diego.expanda.ui.plugins.PluginAddSheet
import dev.diego.expanda.ui.plugins.PluginDetailScreen
import dev.diego.expanda.ui.plugins.PluginEmbeds
import dev.diego.expanda.ui.plugins.PluginListFacts
import dev.diego.expanda.ui.plugins.PluginsList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plugins tab: one list (built-in modules, then installed packs and external plugins) and a
 * detail screen per plugin. [detailId] is hoisted so onboarding can open a specific plugin.
 * Recipes are not here: they are snippet packs and live in Snippets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsScreen(
    plugins: List<PluginRuntimeState>,
    safeMode: Boolean,
    facts: PluginListFacts,
    captureTargets: List<CaptureTargetConfig>,
    detailId: String?,
    onDetailIdChange: (String?) -> Unit,
    embeds: PluginEmbeds,
    paletteTrigger: String,
    searchTrigger: String,
    actionShortcuts: Collection<String>,
    snackbarHostState: SnackbarHostState,
    onSaveTriggers: (search: String, palette: String) -> Unit,
    onSetSafeMode: (Boolean) -> Unit,
    onSetPluginEnabled: (String, Boolean) -> Unit,
    onGrantExternalConsent: (String, Set<PluginCapability>) -> Unit,
    onRevokeExternalConsent: (String) -> Unit,
    onInstallPackBytes: (ByteArray) -> Unit,
    onUninstallPack: (String) -> Unit,
    onRefreshPlugins: () -> Unit,
    onResetStatistics: () -> Unit,
    onSaveCaptureTargetUri: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val catalogStore = remember(context) { PluginCatalogStore(context) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var catalog by remember { mutableStateOf<List<PluginCatalogEntry>>(catalogStore.load()) }
    var hasCatalog by remember { mutableStateOf(catalogStore.hasCatalog()) }

    // A saved or deep-linked id can point at a plugin that no longer exists: show the list instead.
    val detail = plugins.firstOrNull { it.descriptor.id == detailId }
    BackHandler(enabled = detail != null) { onDetailIdChange(null) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes != null) {
                onInstallPackBytes(bytes)
            } else {
                snackbarHostState.showSnackbar(resources.getString(R.string.plg_zip_read_error))
            }
        }
    }

    val catalogPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            val saved = text != null && runCatching { catalogStore.save(text) }.isSuccess
            if (saved) {
                catalog = catalogStore.load()
                hasCatalog = true
            } else {
                snackbarHostState.showSnackbar(resources.getString(R.string.plg_catalog_invalid))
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

    if (detail != null) {
        PluginDetailScreen(
            state = detail,
            embeds = embeds,
            captureTargets = captureTargets,
            stats = facts.stats,
            paletteTrigger = paletteTrigger,
            searchTrigger = searchTrigger,
            actionShortcuts = actionShortcuts,
            onSaveTriggers = onSaveTriggers,
            onBack = { onDetailIdChange(null) },
            onSetPluginEnabled = onSetPluginEnabled,
            onGrantExternalConsent = onGrantExternalConsent,
            onRevokeExternalConsent = onRevokeExternalConsent,
            onUninstallPack = onUninstallPack,
            onResetStatistics = onResetStatistics,
            onPickCaptureFolder = { captureFolderPicker.launch(null) },
            onOpenPlugin = onDetailIdChange,
        )
    } else {
        Column(Modifier.fillMaxSize()) {
            PluginsList(
                plugins = plugins,
                facts = facts,
                safeMode = safeMode,
                onSetSafeMode = onSetSafeMode,
                onOpenDetail = onDetailIdChange,
                onSetPluginEnabled = onSetPluginEnabled,
                onRefreshPlugins = onRefreshPlugins,
                onAddPlugin = { showAdd = true },
            )
        }
    }

    if (showAdd) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showAdd = false }, sheetState = sheetState) {
            PluginAddSheet(
                catalog = catalog,
                hasCatalog = hasCatalog,
                onInstallZip = { zipPicker.launch(arrayOf("application/zip", "*/*")) },
                onImportCatalog = { catalogPicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                onRemoveCatalog = {
                    catalogStore.clear()
                    catalog = emptyList()
                    hasCatalog = false
                },
                onOpenEntryDocs = { uriHandler.openUri(it) },
                onOpenGuide = { uriHandler.openUri("https://github.com/diegomarzaa/expanda/blob/main/docs/PLUGINS.md") },
            )
        }
    }
}
