package dev.diego.expanda.plugin

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import org.json.JSONArray

/**
 * Discovers and communicates with optional external APK plugins implementing
 * [PluginProtocol.ACTION_PLUGIN_PROVIDER] over an explicit ContentProvider v1 IPC boundary.
 *
 * Never uses DexClassLoader, never requests QUERY_ALL_PACKAGES, enforces explicit consent
 * pinned to the provider APK's SHA-256 signing certificate, and applies 2s timeout + circuit breaker.
 */
class ExternalPluginClient(
    private val context: Context,
    private val store: PluginStateStore,
) {
    fun discoverProviders(): List<PluginDescriptor> {
        val intent = Intent(PluginProtocol.ACTION_PLUGIN_PROVIDER)
        val pm = context.packageManager
        // A failing package-manager query must never take the plugin registry down with it.
        val providers = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentContentProviders(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentContentProviders(intent, 0)
            }
        }.getOrDefault(emptyList())
        return providers.mapNotNull { info ->
            val providerInfo = info.providerInfo ?: return@mapNotNull null
            val authority = providerInfo.authority?.substringBefore(';')?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            val packageName = providerInfo.packageName
            if (packageName == context.packageName) return@mapNotNull null
            val sha256 = readSigningSha256(packageName) ?: return@mapNotNull null
            val consent = store.getExternalConsent("ext.$packageName")
            val fallbackName = runCatching {
                providerInfo.loadLabel(pm).toString()
            }.getOrDefault(packageName)

            // Only query metadata over IPC once user has approved and pinned signature,
            // or read lightweight declared manifest metadata from PackageManager first.
            val ipcManifest = if (consent?.granted == true && consent.pinnedSha256 == sha256) {
                callManifest(authority)
            } else {
                null
            }
            val capabilities = ipcManifest?.let {
                PluginProtocol.parseCapabilities(it.getStringArrayList(PluginProtocol.KEY_CAPABILITIES))
            } ?: setOf(PluginCapability.PROVIDE_VARIABLES, PluginCapability.PROVIDE_COMMANDS)

            PluginDescriptor(
                id = "ext.$packageName",
                name = ipcManifest?.getString(PluginProtocol.KEY_NAME).orEmpty().ifBlank { fallbackName },
                description = ipcManifest?.getString(PluginProtocol.KEY_DESCRIPTION)
                    .orEmpty()
                    .ifBlank { "External v1 plugin provider ($packageName)" },
                version = ipcManifest?.getString(PluginProtocol.KEY_VERSION).orEmpty().ifBlank { "1.0.0" },
                source = PluginSource.EXTERNAL_APK,
                isExperimental = false,
                defaultEnabled = false,
                capabilities = capabilities,
                packageName = packageName,
                authority = authority,
                sha256Digest = sha256,
            )
        }
    }

    fun evaluateState(descriptor: PluginDescriptor, safeModeEnabled: Boolean): PluginRuntimeState {
        val id = descriptor.id
        val consent = store.getExternalConsent(id)
        val fault = store.getFaultState(id)
        val enabled = store.isExternalEnabled(id)
        val currentDigest = descriptor.sha256Digest

        val mismatch = consent?.granted == true &&
            currentDigest != null &&
            consent.pinnedSha256 != currentDigest

        val health = when {
            safeModeEnabled -> PluginHealthStatus.ISOLATED_SAFE_MODE
            mismatch -> PluginHealthStatus.SIGNATURE_MISMATCH
            consent?.granted != true -> PluginHealthStatus.UNAPPROVED_CONSENT
            fault.isCircuitOpen -> PluginHealthStatus.FAULT_CIRCUIT_OPEN
            !enabled -> PluginHealthStatus.DISABLED
            else -> PluginHealthStatus.HEALTHY
        }

        return PluginRuntimeState(
            descriptor = descriptor,
            enabled = enabled && !safeModeEnabled,
            consentGranted = consent?.granted == true && !mismatch,
            grantedCapabilities = consent?.grantedCapabilities.orEmpty(),
            pinnedSha256 = consent?.pinnedSha256,
            healthStatus = health,
            consecutiveFailures = fault.consecutiveFailures,
            lastError = fault.lastError ?: if (mismatch) {
                "Signing certificate changed; review and re-approve plugin"
            } else {
                null
            },
        )
    }

    fun resolveVariable(
        state: PluginRuntimeState,
        key: String,
        paramsJson: String,
    ): String? {
        if (!state.isActive) return null
        if (PluginCapability.PROVIDE_VARIABLES !in state.grantedCapabilities) return null
        val authority = state.descriptor.authority ?: return null
        val pkg = state.descriptor.packageName ?: return null
        if (!verifyPinnedSignature(state.descriptor.id, pkg)) return null

        val result = callProvider(
            pluginId = state.descriptor.id,
            authority = authority,
            method = PluginProtocol.METHOD_RESOLVE_VARIABLE,
            arg = key,
            extras = PluginProtocol.bundleOfSingleVar(key, paramsJson),
        )
        return result.getOrNull()?.getString(PluginProtocol.KEY_RESULT_TEXT)
    }

    fun listCommands(state: PluginRuntimeState): List<PluginCommand> {
        if (!state.isActive) return emptyList()
        if (PluginCapability.PROVIDE_COMMANDS !in state.grantedCapabilities) return emptyList()
        val authority = state.descriptor.authority ?: return emptyList()
        val pkg = state.descriptor.packageName ?: return emptyList()
        if (!verifyPinnedSignature(state.descriptor.id, pkg)) return emptyList()

        val response = callProvider(
            pluginId = state.descriptor.id,
            authority = authority,
            method = PluginProtocol.METHOD_LIST_COMMANDS,
        ).getOrNull() ?: return emptyList()

        val raw = response.getString(PluginProtocol.KEY_COMMANDS_JSON).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        PluginCommand(
                            id = obj.getString("id"),
                            pluginId = state.descriptor.id,
                            title = obj.getString("title"),
                            subtitle = obj.optString("subtitle"),
                            shortcut = obj.optString("shortcut"),
                            capability = PluginCapability.PROVIDE_COMMANDS,
                            payload = obj.optString("payload"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun runCommand(state: PluginRuntimeState, command: PluginCommand): Result<String> {
        if (!state.isActive) {
            return Result.failure(IllegalStateException("Plugin '${state.descriptor.name}' is not active"))
        }
        val authority = state.descriptor.authority
            ?: return Result.failure(IllegalStateException("Plugin provider missing authority"))
        val pkg = state.descriptor.packageName
            ?: return Result.failure(IllegalStateException("Plugin provider missing package"))
        if (!verifyPinnedSignature(state.descriptor.id, pkg)) {
            return Result.failure(SecurityException("Plugin signing certificate no longer matches consent"))
        }
        val extras = Bundle().apply {
            putInt(PluginProtocol.KEY_PROTOCOL_VERSION, PluginProtocol.PROTOCOL_VERSION)
            putString(PluginProtocol.KEY_COMMAND_ID, command.id)
            putString(PluginProtocol.KEY_COMMAND_PAYLOAD, command.payload)
        }
        return callProvider(
            pluginId = state.descriptor.id,
            authority = authority,
            method = PluginProtocol.METHOD_RUN_COMMAND,
            arg = command.id,
            extras = extras,
        ).mapCatching { bundle ->
            if (bundle.containsKey(PluginProtocol.KEY_OK) && !bundle.getBoolean(PluginProtocol.KEY_OK, true)) {
                throw IllegalStateException(bundle.getString(PluginProtocol.KEY_ERROR) ?: "Command failed")
            }
            bundle.getString(PluginProtocol.KEY_RESULT_TEXT).orEmpty()
        }
    }

    internal fun verifyPinnedSignature(pluginId: String, packageName: String): Boolean {
        val consent = store.getExternalConsent(pluginId) ?: return false
        if (!consent.granted) return false
        val actualDigest = readSigningSha256(packageName) ?: return false
        if (actualDigest != consent.pinnedSha256) {
            store.setExternalEnabled(pluginId, false)
            return false
        }
        return true
    }

    private fun callManifest(authority: String): Bundle? = PluginProtocol.runWithTimeout {
        context.contentResolver.call(
            Uri.parse("content://$authority"),
            PluginProtocol.METHOD_MANIFEST,
            PluginProtocol.PROTOCOL_VERSION.toString(),
            null,
        )
    }.getOrNull()

    internal fun callProvider(
        pluginId: String,
        authority: String,
        method: String,
        arg: String? = null,
        extras: Bundle? = null,
    ): Result<Bundle> {
        val fault = store.getFaultState(pluginId)
        if (fault.isCircuitOpen) {
            return Result.failure(IllegalStateException("Circuit breaker open: ${fault.lastError}"))
        }
        val outcome = PluginProtocol.runWithTimeout {
            context.contentResolver.call(Uri.parse("content://$authority"), method, arg, extras)
                ?: throw IllegalStateException("Empty response from plugin provider '$authority'")
        }
        outcome.onSuccess { response ->
            val version = response.getInt(PluginProtocol.KEY_PROTOCOL_VERSION, PluginProtocol.PROTOCOL_VERSION)
            if (version != PluginProtocol.PROTOCOL_VERSION) {
                val err = "Unsupported protocol version $version"
                store.recordFailure(pluginId, err)
                return Result.failure(IllegalStateException(err))
            }
            store.recordSuccess(pluginId)
        }.onFailure { error ->
            store.recordFailure(pluginId, error.message ?: error.javaClass.simpleName)
        }
        return outcome
    }

    private fun readSigningSha256(packageName: String): String? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
            val signers = info.signingInfo?.apkContentsSigners ?: return@runCatching null
            signers.firstOrNull()?.toByteArray()?.let(PluginProtocol::sha256Hex)
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()?.let(PluginProtocol::sha256Hex)
        }
    }.getOrNull()
}
