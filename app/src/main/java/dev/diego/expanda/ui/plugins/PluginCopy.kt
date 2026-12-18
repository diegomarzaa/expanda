package dev.diego.expanda.ui.plugins

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.graphics.vector.ImageVector
import dev.diego.expanda.R
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.PluginCapability
import dev.diego.expanda.plugin.PluginHealthStatus
import dev.diego.expanda.plugin.PluginRuntimeState

/** Name, one-line description (detail screen) and icon of an official built-in module. */
internal data class BuiltInCopy(
    @StringRes val nameRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: ImageVector,
)

internal fun builtInCopy(pluginId: String): BuiltInCopy? = when (pluginId) {
    BuiltInPlugins.TEXT_ACTIONS -> BuiltInCopy(R.string.plg_textactions_name, R.string.plg_textactions_desc, Icons.Default.Bolt)
    BuiltInPlugins.COMMAND_PALETTE -> BuiltInCopy(R.string.plg_palette_name, R.string.plg_palette_desc, Icons.Default.Search)
    BuiltInPlugins.CLIPBOARD_HISTORY -> BuiltInCopy(R.string.plg_clipboard_name, R.string.plg_clipboard_desc, Icons.Default.ContentPaste)
    BuiltInPlugins.QUICK_CAPTURE -> BuiltInCopy(R.string.plg_quick_capture_name, R.string.plg_quick_capture_desc, Icons.Default.Edit)
    BuiltInPlugins.SUGGESTIONS -> BuiltInCopy(R.string.plg_suggestions_name, R.string.plg_suggestions_desc, Icons.Default.Lightbulb)
    BuiltInPlugins.USAGE_STATS -> BuiltInCopy(R.string.plg_stats_name, R.string.plg_stats_desc, Icons.Default.QueryStats)
    BuiltInPlugins.IMAGE_SNIPPETS -> BuiltInCopy(R.string.plg_image_name, R.string.plg_image_desc, Icons.Default.Image)
    else -> null
}

@StringRes
internal fun capabilityRes(capability: PluginCapability): Int = when (capability) {
    PluginCapability.PROVIDE_VARIABLES -> R.string.plg_cap_variables
    PluginCapability.PROVIDE_COMMANDS -> R.string.plg_cap_commands
    PluginCapability.PROVIDE_SNIPPET_PACKS -> R.string.plg_cap_snippet_packs
    PluginCapability.QUICK_CAPTURE_TARGET -> R.string.plg_cap_quick_capture
    PluginCapability.RICH_IMAGE_PASTE -> R.string.plg_cap_images
    PluginCapability.USAGE_STATISTICS -> R.string.plg_cap_usage_stats
    PluginCapability.HELPER_IME -> R.string.plg_cap_helper_ime
}

/** Plain-language status of a plugin, never the raw enum name. */
@StringRes
internal fun statusRes(state: PluginRuntimeState): Int = when (state.healthStatus) {
    PluginHealthStatus.HEALTHY -> R.string.plg_status_healthy
    PluginHealthStatus.DISABLED -> R.string.plg_status_disabled
    PluginHealthStatus.ISOLATED_SAFE_MODE -> R.string.plg_status_safe_mode
    PluginHealthStatus.UNAPPROVED_CONSENT -> R.string.plg_status_needs_permission
    PluginHealthStatus.SIGNATURE_MISMATCH -> R.string.plg_status_signature_changed
    PluginHealthStatus.FAULT_CIRCUIT_OPEN -> R.string.plg_status_paused_errors
}

/** Status that replaces the summary in list rows. Null when the plugin is working or simply off. */
@StringRes
internal fun problemRes(state: PluginRuntimeState): Int? = when (state.healthStatus) {
    PluginHealthStatus.HEALTHY, PluginHealthStatus.DISABLED, PluginHealthStatus.ISOLATED_SAFE_MODE -> null
    else -> statusRes(state)
}
