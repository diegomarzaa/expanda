package dev.diego.expanda.plugin

/**
 * Official modules shipped offline with Expanda. The list order is the order shown in the Plugins
 * screen. Some modules store their on/off state in app settings instead of the plugin store.
 */
object BuiltInPlugins {
    const val TEXT_ACTIONS = "core.text_actions"
    const val COMMAND_PALETTE = "core.command_palette"
    const val CLIPBOARD_HISTORY = "core.clipboard_history"
    const val QUICK_CAPTURE = "core.quick_capture"
    const val IMAGE_SNIPPETS = "experimental.image_snippets"
    const val SUGGESTIONS = "core.suggestions"
    const val USAGE_STATS = "core.usage_stats"

    /** Text actions are the core offline editing tools: there is no switch to turn the whole module off. */
    val ALWAYS_ON: Set<String> = setOf(TEXT_ACTIONS)

    /** Their switch is a regular app setting (clipboard watcher, suggestion popup, counters), not a plugin flag. */
    val SETTINGS_BACKED: Set<String> = setOf(CLIPBOARD_HISTORY, SUGGESTIONS, USAGE_STATS)

    /**
     * Core writing features that keep working in Safe Mode. Safe Mode only pauses the extension
     * modules (capture, images, helper keyboard, statistics) and external packs.
     */
    val SAFE_MODE_EXEMPT: Set<String> = setOf(TEXT_ACTIONS, COMMAND_PALETTE, CLIPBOARD_HISTORY, SUGGESTIONS)

    val all: List<PluginDescriptor> = listOf(
        PluginDescriptor(
            id = SUGGESTIONS,
            name = "Suggestions",
            description = "Floating list of matching snippets while you type.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            defaultEnabled = true,
            capabilities = emptySet(),
        ),
        PluginDescriptor(
            id = TEXT_ACTIONS,
            name = "Text actions",
            description = "Transform the selected text or the text before the cursor with a short command.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            defaultEnabled = true,
            capabilities = emptySet(),
        ),
        PluginDescriptor(
            id = COMMAND_PALETTE,
            name = "Command palette",
            description = "Opens a search from any app by typing ,, (by default) to find snippets and actions.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            defaultEnabled = true,
            capabilities = setOf(PluginCapability.PROVIDE_COMMANDS),
        ),
        PluginDescriptor(
            id = CLIPBOARD_HISTORY,
            name = "Clipboard history",
            description = "Keeps what you copy so you can paste it again or turn it into a snippet.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            defaultEnabled = false,
            capabilities = emptySet(),
        ),
        PluginDescriptor(
            id = QUICK_CAPTURE,
            name = "Quick notes to Markdown",
            description = "Saves timestamped notes to the Markdown folder you choose, such as an Obsidian vault.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            defaultEnabled = true,
            capabilities = setOf(PluginCapability.QUICK_CAPTURE_TARGET, PluginCapability.PROVIDE_COMMANDS),
        ),
        PluginDescriptor(
            id = IMAGE_SNIPPETS,
            name = "Image snippets (beta)",
            description = "Attach local PNG images to snippets. When a snippet expands, the image is copied; long-press and paste.",
            version = "0.4.0-exp",
            source = PluginSource.BUILTIN,
            isExperimental = true,
            defaultEnabled = false,
            capabilities = setOf(PluginCapability.RICH_IMAGE_PASTE),
        ),
        PluginDescriptor(
            id = USAGE_STATS,
            name = "Usage statistics",
            description = "Counts your expansions on this device. The counts never leave the phone.",
            version = "1.0.0",
            source = PluginSource.BUILTIN,
            defaultEnabled = false,
            capabilities = setOf(PluginCapability.USAGE_STATISTICS),
        ),
    )

    /** Built-ins whose state lives in the plugin store (everything except the settings-backed and always-on ones). */
    val storeBacked: List<PluginDescriptor> get() = all.filterNot { it.id in SETTINGS_BACKED || it.id in ALWAYS_ON }

    private val byId = all.associateBy(PluginDescriptor::id)

    fun get(id: String): PluginDescriptor? = byId[id]
}
