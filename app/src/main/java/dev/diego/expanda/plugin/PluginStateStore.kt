package dev.diego.expanda.plugin

import android.content.Context
import dev.diego.expanda.data.BackupCodec
import org.json.JSONArray
import org.json.JSONObject

data class ExternalConsentRecord(
    val pluginId: String,
    val granted: Boolean,
    val pinnedSha256: String,
    val grantedCapabilities: Set<PluginCapability>,
    val grantedAt: Long = System.currentTimeMillis(),
)

data class PluginFaultState(
    val consecutiveFailures: Int = 0,
    val lastError: String? = null,
) {
    val isCircuitOpen: Boolean get() = consecutiveFailures >= PluginProtocol.FAILURE_THRESHOLD
}

/**
 * Atomic preference-backed persistence for plugin toggles, Safe Mode, SHA-256 external
 * consent pinning, quick-capture targets, and failure circuit breakers.
 */
class PluginStateStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isSafeModeEnabled(): Boolean = prefs.getBoolean(KEY_SAFE_MODE, false)

    fun setSafeModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SAFE_MODE, enabled).commit()
    }

    fun isBuiltInEnabled(descriptor: PluginDescriptor): Boolean {
        val disabled = prefs.getStringSet(KEY_DISABLED_BUILTIN, emptySet()).orEmpty()
        val enabled = prefs.getStringSet(KEY_ENABLED_BUILTIN, emptySet()).orEmpty()
        return when {
            descriptor.id in disabled -> false
            descriptor.id in enabled -> true
            else -> descriptor.defaultEnabled
        }
    }

    fun setBuiltInEnabled(id: String, enabled: Boolean) {
        val disabledSet = prefs.getStringSet(KEY_DISABLED_BUILTIN, emptySet()).orEmpty().toMutableSet()
        val enabledSet = prefs.getStringSet(KEY_ENABLED_BUILTIN, emptySet()).orEmpty().toMutableSet()
        if (enabled) {
            disabledSet.remove(id)
            enabledSet.add(id)
        } else {
            enabledSet.remove(id)
            disabledSet.add(id)
        }
        prefs.edit()
            .putStringSet(KEY_ENABLED_BUILTIN, enabledSet)
            .putStringSet(KEY_DISABLED_BUILTIN, disabledSet)
            .commit()
    }

    fun isPackEnabled(packId: String): Boolean {
        val disabled = prefs.getStringSet(KEY_DISABLED_PACKS, emptySet()).orEmpty()
        return packId !in disabled
    }

    fun setPackEnabled(packId: String, enabled: Boolean) {
        val disabled = prefs.getStringSet(KEY_DISABLED_PACKS, emptySet()).orEmpty().toMutableSet()
        if (enabled) disabled.remove(packId) else disabled.add(packId)
        prefs.edit().putStringSet(KEY_DISABLED_PACKS, disabled).commit()
    }

    fun isExternalEnabled(pluginId: String): Boolean {
        val enabled = prefs.getStringSet(KEY_ENABLED_EXTERNAL, emptySet()).orEmpty()
        return pluginId in enabled
    }

    fun setExternalEnabled(pluginId: String, enabled: Boolean) {
        val set = prefs.getStringSet(KEY_ENABLED_EXTERNAL, emptySet()).orEmpty().toMutableSet()
        if (enabled) set.add(pluginId) else set.remove(pluginId)
        prefs.edit().putStringSet(KEY_ENABLED_EXTERNAL, set).commit()
    }

    fun getExternalConsent(pluginId: String): ExternalConsentRecord? {
        val raw = prefs.getString(KEY_CONSENTS_JSON, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val entry = root.optJSONObject(pluginId) ?: return null
            val caps = buildSet {
                val arr = entry.optJSONArray("caps") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    runCatching { PluginCapability.valueOf(arr.getString(i)) }.getOrNull()?.let(::add)
                }
            }
            ExternalConsentRecord(
                pluginId = pluginId,
                granted = entry.optBoolean("granted", false),
                pinnedSha256 = entry.optString("sha256", ""),
                grantedCapabilities = caps,
                grantedAt = entry.optLong("grantedAt", 0L),
            )
        }.getOrNull()
    }

    fun saveExternalConsent(record: ExternalConsentRecord) {
        val root = runCatching {
            JSONObject(prefs.getString(KEY_CONSENTS_JSON, "{}") ?: "{}")
        }.getOrElse { JSONObject() }
        root.put(
            record.pluginId,
            JSONObject().apply {
                put("granted", record.granted)
                put("sha256", record.pinnedSha256)
                put("caps", JSONArray(record.grantedCapabilities.map { it.name }))
                put("grantedAt", record.grantedAt)
            },
        )
        prefs.edit().putString(KEY_CONSENTS_JSON, root.toString()).commit()
    }

    fun revokeExternalConsent(pluginId: String) {
        val root = runCatching {
            JSONObject(prefs.getString(KEY_CONSENTS_JSON, "{}") ?: "{}")
        }.getOrElse { JSONObject() }
        root.remove(pluginId)
        val enabledSet = prefs.getStringSet(KEY_ENABLED_EXTERNAL, emptySet()).orEmpty().toMutableSet()
        enabledSet.remove(pluginId)
        prefs.edit()
            .putString(KEY_CONSENTS_JSON, root.toString())
            .putStringSet(KEY_ENABLED_EXTERNAL, enabledSet)
            .commit()
    }

    fun getFaultState(pluginId: String): PluginFaultState {
        val raw = prefs.getString(KEY_FAULTS_JSON, null) ?: return PluginFaultState()
        return runCatching {
            val obj = JSONObject(raw).optJSONObject(pluginId) ?: return PluginFaultState()
            PluginFaultState(
                consecutiveFailures = obj.optInt("failures", 0),
                lastError = obj.optString("error").takeIf(String::isNotBlank),
            )
        }.getOrDefault(PluginFaultState())
    }

    fun recordSuccess(pluginId: String) {
        updateFault(pluginId, PluginFaultState())
    }

    fun recordFailure(pluginId: String, error: String): PluginFaultState {
        val prev = getFaultState(pluginId)
        val next = PluginFaultState(
            consecutiveFailures = prev.consecutiveFailures + 1,
            lastError = error,
        )
        updateFault(pluginId, next)
        return next
    }

    fun resetFault(pluginId: String) {
        updateFault(pluginId, PluginFaultState())
    }

    private fun updateFault(pluginId: String, state: PluginFaultState) {
        val root = runCatching {
            JSONObject(prefs.getString(KEY_FAULTS_JSON, "{}") ?: "{}")
        }.getOrElse { JSONObject() }
        if (state.consecutiveFailures == 0 && state.lastError == null) {
            root.remove(pluginId)
        } else {
            root.put(
                pluginId,
                JSONObject().apply {
                    put("failures", state.consecutiveFailures)
                    put("error", state.lastError.orEmpty())
                },
            )
        }
        prefs.edit().putString(KEY_FAULTS_JSON, root.toString()).commit()
    }

    fun getCaptureTargets(): List<CaptureTargetConfig> {
        val raw = prefs.getString(KEY_CAPTURE_TARGETS, null) ?: return defaultCaptureTargets()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    add(
                        CaptureTargetConfig(
                            id = item.getString("id"),
                            name = item.getString("name"),
                            treeUri = item.optString("treeUri").takeIf(String::isNotBlank),
                            fileNameTemplate = item.optString("fileNameTemplate", "{date}.md"),
                            appendTimestamp = item.optBoolean("appendTimestamp", true),
                        ),
                    )
                }
            }.ifEmpty { defaultCaptureTargets() }
        }.getOrElse { defaultCaptureTargets() }
    }

    fun saveCaptureTargets(targets: List<CaptureTargetConfig>) {
        val arr = JSONArray().apply {
            targets.forEach { target ->
                put(
                    JSONObject().apply {
                        put("id", target.id)
                        put("name", target.name)
                        put("treeUri", target.treeUri.orEmpty())
                        put("fileNameTemplate", target.fileNameTemplate)
                        put("appendTimestamp", target.appendTimestamp)
                    },
                )
            }
        }
        prefs.edit().putString(KEY_CAPTURE_TARGETS, arr.toString()).commit()
    }

    fun exportSnapshot(): BackupCodec.PluginSnapshot {
        val enabledIds = BuiltInPlugins.storeBacked
            .filter(::isBuiltInEnabled)
            .mapTo(linkedSetOf()) { it.id }
        val disabledIds = BuiltInPlugins.storeBacked
            .filterNot(::isBuiltInEnabled)
            .mapTo(linkedSetOf()) { it.id }
        return BackupCodec.PluginSnapshot(
            enabledIds = enabledIds + prefs.getStringSet(KEY_ENABLED_EXTERNAL, emptySet()).orEmpty(),
            disabledBuiltInIds = disabledIds + prefs.getStringSet(KEY_DISABLED_PACKS, emptySet()).orEmpty(),
        )
    }

    fun restoreSnapshot(snapshot: BackupCodec.PluginSnapshot) {
        val builtInDisabled = snapshot.disabledBuiltInIds.filter { BuiltInPlugins.get(it) != null }.toSet()
        val builtInEnabled = snapshot.enabledIds.filter { BuiltInPlugins.get(it) != null }.toSet()
        val disabledPacks = snapshot.disabledBuiltInIds.filter { BuiltInPlugins.get(it) == null }.toSet()
        val externalEnabled = snapshot.enabledIds.filter { BuiltInPlugins.get(it) == null }.toSet()
        prefs.edit()
            .putStringSet(KEY_ENABLED_BUILTIN, builtInEnabled)
            .putStringSet(KEY_DISABLED_BUILTIN, builtInDisabled)
            .putStringSet(KEY_DISABLED_PACKS, disabledPacks)
            .putStringSet(KEY_ENABLED_EXTERNAL, externalEnabled)
            .commit()
    }

    fun resetAll() {
        prefs.edit().clear().commit()
    }

    private fun defaultCaptureTargets(): List<CaptureTargetConfig> = listOf(
        CaptureTargetConfig(
            id = "daily_note",
            name = "Daily Note (Markdown)",
            fileNameTemplate = "{date}.md",
            appendTimestamp = true,
        ),
        CaptureTargetConfig(
            id = "inbox",
            name = "Inbox Notes",
            fileNameTemplate = "Inbox.md",
            appendTimestamp = true,
        ),
    )

    companion object {
        private const val PREFS_NAME = "expanda_plugins"
        private const val KEY_SAFE_MODE = "safe_mode"
        private const val KEY_ENABLED_BUILTIN = "enabled_builtin"
        private const val KEY_DISABLED_BUILTIN = "disabled_builtin"
        private const val KEY_DISABLED_PACKS = "disabled_packs"
        private const val KEY_ENABLED_EXTERNAL = "enabled_external"
        private const val KEY_CONSENTS_JSON = "external_consents_json"
        private const val KEY_FAULTS_JSON = "faults_json"
        private const val KEY_CAPTURE_TARGETS = "capture_targets_json"
    }
}
