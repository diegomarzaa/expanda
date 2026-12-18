package dev.diego.expanda.plugin

enum class PluginSource {
    BUILTIN,
    DECLARATIVE_PACK,
    EXTERNAL_APK,
}

/** Capabilities a plugin may declare. Human-readable wording lives in the UI layer (`ui/plugins/PluginCopy.kt`). */
enum class PluginCapability {
    PROVIDE_VARIABLES,
    PROVIDE_COMMANDS,
    PROVIDE_SNIPPET_PACKS,
    QUICK_CAPTURE_TARGET,
    RICH_IMAGE_PASTE,
    USAGE_STATISTICS,
    HELPER_IME,
}

enum class PluginHealthStatus {
    HEALTHY,
    DISABLED,
    ISOLATED_SAFE_MODE,
    UNAPPROVED_CONSENT,
    SIGNATURE_MISMATCH,
    FAULT_CIRCUIT_OPEN,
}

data class PluginDescriptor(
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val source: PluginSource,
    val isExperimental: Boolean = false,
    val defaultEnabled: Boolean = false,
    val capabilities: Set<PluginCapability> = emptySet(),
    val packageName: String? = null,
    val authority: String? = null,
    val sha256Digest: String? = null,
)

data class PluginRuntimeState(
    val descriptor: PluginDescriptor,
    val enabled: Boolean,
    val consentGranted: Boolean = true,
    val grantedCapabilities: Set<PluginCapability> = descriptor.capabilities,
    val pinnedSha256: String? = descriptor.sha256Digest,
    val healthStatus: PluginHealthStatus = PluginHealthStatus.HEALTHY,
    val consecutiveFailures: Int = 0,
    val lastError: String? = null,
) {
    val isActive: Boolean
        get() = enabled && consentGranted && healthStatus == PluginHealthStatus.HEALTHY
}

data class PluginCommand(
    val id: String,
    val pluginId: String,
    val title: String,
    val subtitle: String = "",
    val shortcut: String = "",
    val capability: PluginCapability = PluginCapability.PROVIDE_COMMANDS,
    val payload: String = "",
)

data class CaptureTargetConfig(
    val id: String,
    val name: String,
    val treeUri: String? = null,
    val fileNameTemplate: String = "{date}.md",
    val appendTimestamp: Boolean = true,
)
