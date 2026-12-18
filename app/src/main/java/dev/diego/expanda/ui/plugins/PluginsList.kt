package dev.diego.expanda.ui.plugins

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.DashboardStats
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.PluginHealthStatus
import dev.diego.expanda.plugin.PluginRuntimeState
import dev.diego.expanda.plugin.PluginSource
import dev.diego.expanda.ui.settings.SettingsRow

/** What the built-in rows summarise. Gathered by the screen so the rows stay plain. */
data class PluginListFacts(
    val actionsEnabled: Int,
    val actionsTotal: Int,
    val paletteTrigger: String,
    val clipboardCount: Int,
    val captureLinked: Boolean,
    val stats: DashboardStats,
)

/**
 * Plugins list, in the same visual language as Settings: one flat list, sections separated by a
 * small heading, and a single "Add plugin" row at the end. Safe Mode dims the modules it pauses.
 */
@Composable
internal fun PluginsList(
    plugins: List<PluginRuntimeState>,
    facts: PluginListFacts,
    safeMode: Boolean,
    onSetSafeMode: (Boolean) -> Unit,
    onOpenDetail: (String) -> Unit,
    onSetPluginEnabled: (String, Boolean) -> Unit,
    onRefreshPlugins: () -> Unit,
    onAddPlugin: () -> Unit,
) {
    val builtIns = plugins.filter { it.descriptor.source == PluginSource.BUILTIN }
    val installed = plugins.filter { it.descriptor.source != PluginSource.BUILTIN }

    LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (safeMode) {
            item(key = "safe-mode") { SafeModeBanner(onTurnOff = { onSetSafeMode(false) }) }
        }

        item(key = "header-builtin") { SectionHeader(text = stringResource(R.string.plg_group_included)) }
        items(builtIns, key = { it.descriptor.id }) { state ->
            BuiltInRow(
                state = state,
                facts = facts,
                safeMode = safeMode,
                onOpen = { onOpenDetail(state.descriptor.id) },
                onToggle = { onSetPluginEnabled(state.descriptor.id, it) },
            )
        }

        if (installed.isNotEmpty()) {
            item(key = "header-installed") {
                SectionHeader(
                    text = stringResource(R.string.plg_group_installed),
                    trailing = {
                        IconButton(onClick = onRefreshPlugins) {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.plg_refresh))
                        }
                    },
                )
            }
            items(installed, key = { it.descriptor.id }) { state ->
                InstalledRow(
                    state = state,
                    safeMode = safeMode,
                    onOpen = { onOpenDetail(state.descriptor.id) },
                    onToggle = { onSetPluginEnabled(state.descriptor.id, it) },
                )
            }
        }

        item(key = "add") {
            SettingsRow(
                icon = Icons.Default.Add,
                title = stringResource(R.string.plg_add_title),
                onClick = onAddPlugin,
            )
        }
    }
}

@Composable
private fun SafeModeBanner(onTurnOff: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
        Spacer(Modifier.width(12.dp))
        Text(
            text = stringResource(R.string.plg_safe_mode_banner),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onTurnOff) { Text(stringResource(R.string.plg_safe_mode_turn_off)) }
    }
}

@Composable
private fun SectionHeader(text: String, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing()
    }
}

@Composable
private fun BuiltInRow(
    state: PluginRuntimeState,
    facts: PluginListFacts,
    safeMode: Boolean,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val id = state.descriptor.id
    val copy = builtInCopy(id)
    val name = copy?.let { stringResource(it.nameRes) } ?: state.descriptor.name
    val dimmed = state.healthStatus == PluginHealthStatus.ISOLATED_SAFE_MODE
    val alwaysOn = id in BuiltInPlugins.ALWAYS_ON
    // Dimmed rows carry no text: the banner at the top already says why.
    val problem = problemRes(state)?.let { stringResource(it) }
    val summary = when {
        dimmed -> null
        problem != null -> problem
        !state.enabled && !alwaysOn -> stringResource(R.string.plg_off)
        else -> builtInSummary(id, facts)
    }
    PluginListRow(
        name = name,
        tag = if (state.descriptor.isExperimental) stringResource(R.string.plg_beta_chip) else null,
        summary = summary,
        isProblem = problem != null && !dimmed,
        icon = copy?.icon ?: Icons.Default.Extension,
        dimmed = dimmed && safeMode,
        onOpen = onOpen,
        switchChecked = if (alwaysOn) null else state.enabled,
        switchEnabled = !dimmed,
        onToggle = onToggle,
    )
}

@Composable
private fun builtInSummary(id: String, facts: PluginListFacts): String? = when (id) {
    BuiltInPlugins.TEXT_ACTIONS -> stringResource(R.string.plg_summary_actions, facts.actionsEnabled, facts.actionsTotal)
    BuiltInPlugins.COMMAND_PALETTE -> facts.paletteTrigger.takeIf(String::isNotBlank)
        ?.let { stringResource(R.string.plg_summary_palette, it) }
        ?: stringResource(R.string.plg_summary_palette_none)
    BuiltInPlugins.CLIPBOARD_HISTORY -> pluralStringResource(
        R.plurals.plg_summary_clipboard,
        facts.clipboardCount,
        facts.clipboardCount,
    )
    BuiltInPlugins.QUICK_CAPTURE -> stringResource(
        if (facts.captureLinked) R.string.plg_summary_capture_linked else R.string.plg_summary_capture_none,
    )
    BuiltInPlugins.USAGE_STATS -> pluralStringResource(
        R.plurals.plg_stats_expansions,
        facts.stats.totalExpansions.toInt(),
        facts.stats.totalExpansions.toInt(),
    )
    BuiltInPlugins.IMAGE_SNIPPETS -> stringResource(R.string.plg_summary_images)
    BuiltInPlugins.SUGGESTIONS -> stringResource(R.string.plg_summary_suggestions)
    else -> null
}

@Composable
private fun InstalledRow(
    state: PluginRuntimeState,
    safeMode: Boolean,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val name = state.descriptor.name
    val dimmed = state.healthStatus == PluginHealthStatus.ISOLATED_SAFE_MODE
    val problem = problemRes(state)?.let { stringResource(it) }
    val summary = when {
        dimmed -> null
        problem != null -> problem
        else -> state.descriptor.description
    }
    PluginListRow(
        name = name,
        summary = summary,
        isProblem = problem != null && !dimmed,
        icon = Icons.Default.Extension,
        dimmed = dimmed && safeMode,
        onOpen = onOpen,
        switchChecked = if (state.consentGranted) state.enabled else null,
        switchEnabled = !dimmed,
        onToggle = onToggle,
    )
}

/** One compact row: icon, name, one summary line, optional trailing control. Tapping the row opens its details. */
@Composable
private fun PluginListRow(
    name: String,
    tag: String? = null,
    summary: String?,
    isProblem: Boolean,
    icon: ImageVector,
    dimmed: Boolean,
    onOpen: () -> Unit,
    switchChecked: Boolean?,
    switchEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val openLabel = stringResource(R.string.plg_open_details)
    ListItem(
        modifier = Modifier
            .alpha(if (dimmed) 0.38f else 1f)
            .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onOpen),
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                if (tag != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        tag,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
        },
        supportingContent = if (summary == null) null else {
            {
                Text(
                    summary,
                    maxLines = 1,
                    color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = {
            if (switchChecked != null) {
                Switch(
                    checked = switchChecked,
                    onCheckedChange = onToggle,
                    enabled = switchEnabled,
                    modifier = Modifier.semantics { contentDescription = name },
                )
            }
        },
    )
}
