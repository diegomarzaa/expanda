package dev.diego.expanda.plugin

import android.content.Context
import dev.diego.expanda.R
import dev.diego.expanda.data.BackupCodec
import dev.diego.expanda.data.EspansoSourceFile
import dev.diego.expanda.data.EspansoSourceImportResult
import dev.diego.expanda.data.EspansoSourceRepository
import dev.diego.expanda.data.EspansoYamlCodec
import dev.diego.expanda.data.ImportConflictStrategy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Unified Obsidian-style plugin hub coordinating:
 * - Official built-in & experimental toggleable modules ([BuiltInPlugins])
 * - Local zero-code `.zip` packs ([DeclarativePluginLoader])
 * - External v1 ContentProvider APKs with consent + SHA-256 pinning ([ExternalPluginClient])
 * - Safe Mode circuit isolation.
 */
class PluginRegistry(
    private val context: Context,
) {
    val stateStore = PluginStateStore(context)
    val declarativeLoader = DeclarativePluginLoader(context)
    val externalClient = ExternalPluginClient(context, stateStore)
    val quickCapture = QuickCaptureExecutor(context)
    val imageStore = ImageSnippetStore(context)

    private val mutableSafeMode = MutableStateFlow(stateStore.isSafeModeEnabled())
    val safeMode: StateFlow<Boolean> = mutableSafeMode.asStateFlow()

    private val mutablePlugins = MutableStateFlow<List<PluginRuntimeState>>(emptyList())
    val plugins: StateFlow<List<PluginRuntimeState>> = mutablePlugins.asStateFlow()

    private val mutableInstalledPacks = MutableStateFlow<List<LoadedDeclarativePack>>(emptyList())
    val installedPacks: StateFlow<List<LoadedDeclarativePack>> = mutableInstalledPacks.asStateFlow()

    private val mutableCaptureTargets = MutableStateFlow(stateStore.getCaptureTargets())
    val captureTargets: StateFlow<List<CaptureTargetConfig>> = mutableCaptureTargets.asStateFlow()

    private val mutableNoteMenus = MutableStateFlow(stateStore.getNoteMenus())
    val noteMenus: StateFlow<NoteMenus> = mutableNoteMenus.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        val safe = stateStore.isSafeModeEnabled()
        mutableSafeMode.value = safe

        val builtIns = BuiltInPlugins.all.map { descriptor ->
            // Settings-backed modules are overwritten by the ViewModel with their real setting.
            val prefEnabled = when (descriptor.id) {
                in BuiltInPlugins.ALWAYS_ON -> true
                in BuiltInPlugins.SETTINGS_BACKED -> false
                else -> stateStore.isBuiltInEnabled(descriptor)
            }
            val isolatedBySafeMode = safe && descriptor.id !in BuiltInPlugins.SAFE_MODE_EXEMPT
            val effectiveEnabled = prefEnabled && !isolatedBySafeMode
            PluginRuntimeState(
                descriptor = descriptor,
                enabled = effectiveEnabled,
                consentGranted = true,
                grantedCapabilities = descriptor.capabilities,
                healthStatus = when {
                    isolatedBySafeMode -> PluginHealthStatus.ISOLATED_SAFE_MODE
                    !effectiveEnabled -> PluginHealthStatus.DISABLED
                    else -> PluginHealthStatus.HEALTHY
                },
            )
        }

        val packs = declarativeLoader.listInstalled()
        mutableInstalledPacks.value = packs
        val packStates = packs.map { loaded ->
            val prefEnabled = stateStore.isPackEnabled(loaded.descriptor.id)
            val effectiveEnabled = prefEnabled && !safe
            PluginRuntimeState(
                descriptor = loaded.descriptor,
                enabled = effectiveEnabled,
                consentGranted = true,
                grantedCapabilities = loaded.descriptor.capabilities,
                healthStatus = when {
                    safe -> PluginHealthStatus.ISOLATED_SAFE_MODE
                    !effectiveEnabled -> PluginHealthStatus.DISABLED
                    else -> PluginHealthStatus.HEALTHY
                },
            )
        }

        val externalStates = externalClient.discoverProviders().map { descriptor ->
            externalClient.evaluateState(descriptor, safe)
        }

        mutablePlugins.value = builtIns + packStates + externalStates
        mutableNoteMenus.value = stateStore.getNoteMenus()
        mutableCaptureTargets.value = stateStore.getCaptureTargets()
    }

    fun isEnabled(pluginId: String): Boolean =
        plugins.value.firstOrNull { it.descriptor.id == pluginId }?.isActive == true

    fun setSafeMode(enabled: Boolean) {
        stateStore.setSafeModeEnabled(enabled)
        refresh()
    }

    fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        if (BuiltInPlugins.get(pluginId) != null) {
            // Settings-backed and always-on modules are switched through their own settings (see MainViewModel).
            if (pluginId !in BuiltInPlugins.SETTINGS_BACKED && pluginId !in BuiltInPlugins.ALWAYS_ON) {
                stateStore.setBuiltInEnabled(pluginId, enabled)
            }
        } else if (installedPacks.value.any { it.descriptor.id == pluginId }) {
            stateStore.setPackEnabled(pluginId, enabled)
        } else {
            if (enabled) {
                val consent = stateStore.getExternalConsent(pluginId)
                require(consent?.granted == true) {
                    "Approve plugin permissions before enabling '$pluginId'"
                }
            }
            stateStore.setExternalEnabled(pluginId, enabled)
        }
        refresh()
    }

    fun grantExternalConsent(
        pluginId: String,
        capabilities: Set<PluginCapability>,
        enableNow: Boolean = true,
    ) {
        val state = plugins.value.firstOrNull { it.descriptor.id == pluginId }
            ?: throw IllegalArgumentException("External plugin '$pluginId' is not installed")
        val digest = state.descriptor.sha256Digest
            ?: throw IllegalStateException("External plugin signing certificate unavailable")
        stateStore.saveExternalConsent(
            ExternalConsentRecord(
                pluginId = pluginId,
                granted = true,
                pinnedSha256 = digest,
                grantedCapabilities = capabilities.intersect(state.descriptor.capabilities),
            ),
        )
        stateStore.resetFault(pluginId)
        if (enableNow) {
            stateStore.setExternalEnabled(pluginId, true)
        }
        refresh()
    }

    fun revokeExternalConsent(pluginId: String) {
        stateStore.revokeExternalConsent(pluginId)
        stateStore.resetFault(pluginId)
        refresh()
    }

    fun installDeclarativePack(bytes: ByteArray): LoadedDeclarativePack {
        val loaded = declarativeLoader.installZip(bytes)
        stateStore.setPackEnabled(loaded.descriptor.id, true)
        refresh()
        return loaded
    }

    fun uninstallDeclarativePack(pluginId: String): Boolean {
        val removed = declarativeLoader.uninstall(pluginId)
        if (removed) refresh()
        return removed
    }

    fun saveCaptureTargets(targets: List<CaptureTargetConfig>) {
        stateStore.saveCaptureTargets(targets)
        mutableCaptureTargets.value = stateStore.getCaptureTargets()
    }

    fun setNoteMenus(menus: NoteMenus) {
        stateStore.saveNoteMenus(menus)
        mutableNoteMenus.value = menus
    }

    fun resolveVariable(pluginId: String, key: String, paramsJson: String): String? {
        if (safeMode.value) return null
        val pack = installedPacks.value.firstOrNull {
            it.descriptor.id == pluginId && stateStore.isPackEnabled(pluginId)
        }
        if (pack != null) {
            return pack.variables[key]
        }
        val externalState = plugins.value.firstOrNull {
            it.descriptor.id == pluginId && it.descriptor.source == PluginSource.EXTERNAL_APK
        } ?: return null
        return externalClient.resolveVariable(externalState, key, paramsJson)
    }

    fun allCommands(): List<PluginCommand> {
        if (safeMode.value) return emptyList()
        val result = mutableListOf<PluginCommand>()
        if (isEnabled(BuiltInPlugins.QUICK_CAPTURE) && noteMenus.value.palette) {
            captureTargets.value.forEach { target ->
                result += PluginCommand(
                    id = "builtin.capture.${target.id}",
                    pluginId = BuiltInPlugins.QUICK_CAPTURE,
                    title = context.getString(R.string.svc_note_to, target.name),
                    capability = PluginCapability.QUICK_CAPTURE_TARGET,
                    payload = target.id,
                )
            }
        }
        installedPacks.value.forEach { pack ->
            if (stateStore.isPackEnabled(pack.descriptor.id)) {
                result += pack.commands
            }
        }
        plugins.value.filter { it.descriptor.source == PluginSource.EXTERNAL_APK && it.isActive }.forEach { state ->
            result += externalClient.listCommands(state)
        }
        return result
    }

    fun runCommand(command: PluginCommand): Result<String> {
        val pack = installedPacks.value.firstOrNull { it.descriptor.id == command.pluginId }
        if (pack != null) {
            if (!isEnabled(pack.descriptor.id)) {
                return Result.failure(IllegalStateException("Plugin pack '${pack.descriptor.name}' is disabled"))
            }
            return Result.success(command.payload)
        }
        val state = plugins.value.firstOrNull { it.descriptor.id == command.pluginId }
            ?: return Result.failure(IllegalStateException("Plugin '${command.pluginId}' not found"))
        return externalClient.runCommand(state, command).also { refresh() }
    }

    fun exportSnapshot(): BackupCodec.PluginSnapshot = stateStore.exportSnapshot()

    fun restoreSnapshot(snapshot: BackupCodec.PluginSnapshot) {
        stateStore.restoreSnapshot(snapshot)
        refresh()
    }

    fun reset() {
        stateStore.resetAll()
        quickCapture.clearRecent()
        installedPacks.value.forEach { declarativeLoader.uninstall(it.descriptor.id) }
        refresh()
    }
}
