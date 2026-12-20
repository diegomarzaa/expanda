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

/** Where a note goes inside its file. */
enum class NotePlacement { END, START, HEADING }

/** A place to save quick notes. The first one in the list is the main one. */
data class CaptureTargetConfig(
    val id: String,
    val name: String,
    /** Folder picked by the user, or null to keep the notes inside Expanda. */
    val treeUri: String? = null,
    /** Path inside the folder. Supports the date tokens of [NoteFormat] and `/` for subfolders. */
    val fileNameTemplate: String = "{date}.md",
    /** How each note is written, see [NoteFormat]. */
    val format: String = NoteFormat.TIMED_LIST,
    val placement: NotePlacement = NotePlacement.END,
    /** Heading that receives the notes when [placement] is [NotePlacement.HEADING]. */
    val heading: String = "",
    /** Typing this in any app opens a note box for this destination. Empty means none. */
    val trigger: String = "",
)

/** Optional places where saving a note is offered, besides snippets. */
data class NoteMenus(
    val selectedText: Boolean = true,
    val share: Boolean = true,
    val palette: Boolean = false,
)
