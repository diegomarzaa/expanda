package dev.diego.expanda.plugin

enum class PluginSource {
    BUILTIN,
    DECLARATIVE_PACK,
    EXTERNAL_APK,
}

enum class PluginCapability(val title: String, val riskNote: String) {
    PROVIDE_VARIABLES("Dynamic variables", "Provides computed values for {{variable}} templates"),
    PROVIDE_COMMANDS("Command Palette commands", "Adds entries to the global ;; command palette"),
    PROVIDE_SNIPPET_PACKS("Snippet packs", "Supplies curated YAML match sets"),
    QUICK_CAPTURE_TARGET("Quick Capture notes", "Appends quick notes to linked Markdown folders"),
    AUTOMATION_ACTION("Automation intents", "Triggers configured Tasker, Termux, or app Intents"),
    RICH_IMAGE_PASTE("Image snippets", "Attaches local PNG images to snippets and clipboard"),
    USAGE_STATISTICS("Usage statistics", "Displays local snippet usage breakdown"),
    HELPER_IME("Helper keyboard IME", "Provides an optional image & clipboard paste keyboard"),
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

enum class RecipeCategory(val label: String) {
    PRODUCTIVITY("Productivity"),
    DEVELOPER("Developer"),
    SPANISH("Español"),
    NOTES("Notes & Obsidian"),
    AUTOMATION("Automation"),
    UTILS("Utilities"),
}

data class RecipePack(
    val id: String,
    val title: String,
    val description: String,
    val category: RecipeCategory,
    val author: String = "Expanda",
    val version: String = "1.0.0",
    val tags: Set<String> = emptySet(),
    val yamlContent: String,
)

data class CaptureTargetConfig(
    val id: String,
    val name: String,
    val treeUri: String? = null,
    val fileNameTemplate: String = "{date}.md",
    val appendTimestamp: Boolean = true,
)

data class RemoteCatalogEntry(
    val id: String,
    val name: String,
    val description: String,
    val kind: String,
    val minProtocolVersion: Int,
    val docsUrl: String,
)
