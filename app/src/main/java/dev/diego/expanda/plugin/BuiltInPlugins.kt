package dev.diego.expanda.plugin

/** Official modular capabilities shipped offline with Expanda and toggleable per-module. */
object BuiltInPlugins {
    const val COMMAND_PALETTE = "core.command_palette"
    const val QUICK_CAPTURE = "core.quick_capture"
    const val AUTOMATION_BRIDGE = "core.automation_bridge"
    const val USAGE_STATS = "core.usage_stats"
    const val IMAGE_SNIPPETS = "experimental.image_snippets"
    const val HELPER_IME = "experimental.helper_ime"

    val all: List<PluginDescriptor> = listOf(
        PluginDescriptor(
            id = COMMAND_PALETTE,
            name = "Command Palette",
            description = "Quick in-editor search and command launcher activated with your palette trigger (default ;;).",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            isExperimental = false,
            defaultEnabled = true,
            capabilities = setOf(PluginCapability.PROVIDE_COMMANDS),
        ),
        PluginDescriptor(
            id = QUICK_CAPTURE,
            name = "Quick Capture to Markdown",
            description = "Append timestamped notes to Obsidian/Logseq Markdown vaults via SAF folder links or Android Share.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            isExperimental = false,
            defaultEnabled = true,
            capabilities = setOf(PluginCapability.QUICK_CAPTURE_TARGET, PluginCapability.PROVIDE_COMMANDS),
        ),
        PluginDescriptor(
            id = AUTOMATION_BRIDGE,
            name = "Automation Bridge (Tasker / Termux)",
            description = "Trigger configured local app Intents or broadcasts from snippet expansions without background permissions.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            isExperimental = false,
            defaultEnabled = true,
            capabilities = setOf(PluginCapability.AUTOMATION_ACTION),
        ),
        PluginDescriptor(
            id = USAGE_STATS,
            name = "Usage Statistics & Breakdown",
            description = "Track local expansion counters, top apps, and time saved. Off by default to keep UI minimal.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            isExperimental = false,
            defaultEnabled = false,
            capabilities = setOf(PluginCapability.USAGE_STATISTICS),
        ),
        PluginDescriptor(
            id = IMAGE_SNIPPETS,
            name = "Image Snippets (Experimental)",
            description = "Attach local PNG images to snippets for clipboard URI paste or Helper IME commitContent (barccelo/expanda pattern).",
            version = "0.4.0-exp",
            source = PluginSource.BUILTIN,
            isExperimental = true,
            defaultEnabled = false,
            capabilities = setOf(PluginCapability.RICH_IMAGE_PASTE),
        ),
        PluginDescriptor(
            id = HELPER_IME,
            name = "Helper IME Bridge (Experimental)",
            description = "Optional zero-QWERTY utility keyboard providing rich image commitContent & clipboard picks on demand.",
            version = "0.4.0-exp",
            source = PluginSource.BUILTIN,
            isExperimental = true,
            defaultEnabled = false,
            capabilities = setOf(PluginCapability.HELPER_IME, PluginCapability.RICH_IMAGE_PASTE),
        ),
    )

    private val byId = all.associateBy(PluginDescriptor::id)

    fun get(id: String): PluginDescriptor? = byId[id]
}
