package dev.diego.expanda.ui.plugins

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.DashboardStats
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.PluginCapability
import dev.diego.expanda.plugin.PluginHealthStatus
import dev.diego.expanda.plugin.PluginRuntimeState
import dev.diego.expanda.plugin.PluginSource
import dev.diego.expanda.ui.settings.ExpandableDetails
import dev.diego.expanda.ui.settings.SettingsDivider
import dev.diego.expanda.ui.settings.SettingsRow
import dev.diego.expanda.ui.settings.SettingsSwitchRow

/**
 * Composables that a plugin screen embeds from elsewhere. Lists take the leftover height
 * ([Modifier] carries the weight), the suggestion panel is a plain column.
 */
class PluginEmbeds(
    val textActions: @Composable (Modifier) -> Unit,
    val clipboard: @Composable (Modifier) -> Unit,
    val suggestions: @Composable () -> Unit,
)

/** Settings-style screen for one plugin: switch first, its own settings, then permissions and folded technical details. */
@Composable
internal fun PluginDetailScreen(
    state: PluginRuntimeState,
    embeds: PluginEmbeds,
    captureTargets: List<CaptureTargetConfig>,
    stats: DashboardStats,
    paletteTrigger: String,
    searchTrigger: String,
    actionShortcuts: Collection<String>,
    onSaveTriggers: (search: String, palette: String) -> Unit,
    onBack: () -> Unit,
    onSetPluginEnabled: (String, Boolean) -> Unit,
    onGrantExternalConsent: (String, Set<PluginCapability>) -> Unit,
    onRevokeExternalConsent: (String) -> Unit,
    onUninstallPack: (String) -> Unit,
    onResetStatistics: () -> Unit,
    onPickCaptureFolder: () -> Unit,
    onOpenPlugin: (String) -> Unit,
) {
    val context = LocalContext.current
    val descriptor = state.descriptor
    val id = descriptor.id
    val copy = builtInCopy(id)
    val name = copy?.let { stringResource(it.nameRes) } ?: descriptor.name
    val description = copy?.let { stringResource(it.descriptionRes) } ?: descriptor.description
    val isExternal = descriptor.source == PluginSource.EXTERNAL_APK
    val alwaysOn = id in BuiltInPlugins.ALWAYS_ON
    val needsConsent = isExternal && !state.consentGranted || state.healthStatus == PluginHealthStatus.SIGNATURE_MISMATCH
    val embedded = id == BuiltInPlugins.TEXT_ACTIONS || id == BuiltInPlugins.CLIPBOARD_HISTORY
    var showConsent by remember { mutableStateOf(false) }

    val header: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.plg_back))
            }
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (id != BuiltInPlugins.TEXT_ACTIONS) {
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        if (!alwaysOn && state.consentGranted) {
            SettingsSwitchRow(
                icon = copy?.icon ?: Icons.Default.Security,
                title = stringResource(R.string.plg_enabled),
                checked = state.enabled,
                onCheckedChange = { onSetPluginEnabled(id, it) },
            )
        }
        if (needsConsent) {
            SettingsRow(
                icon = Icons.Default.Security,
                title = stringResource(R.string.plg_detail_review),
                summary = stringResource(R.string.plg_detail_external_note),
                onClick = { showConsent = true },
            )
        }
    }

    val footer: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            if (isExternal && state.consentGranted) {
                SettingsRow(
                    icon = Icons.Default.Security,
                    title = stringResource(R.string.plg_detail_revoke),
                    destructive = true,
                    onClick = { onRevokeExternalConsent(id) },
                )
            }
            if (descriptor.source == PluginSource.DECLARATIVE_PACK) {
                SettingsRow(
                    icon = Icons.Default.Delete,
                    title = stringResource(R.string.plg_detail_uninstall),
                    destructive = true,
                    onClick = {
                        onUninstallPack(id)
                        onBack()
                    },
                )
            }
            if (descriptor.capabilities.isNotEmpty()) {
                SettingsDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(
                        stringResource(R.string.plg_detail_permissions),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    descriptor.capabilities.forEach { capability ->
                        Text(
                            "• " + stringResource(capabilityRes(capability)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (descriptor.source != PluginSource.BUILTIN) {
                ExpandableDetails(title = stringResource(R.string.plg_detail_technical)) {
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            TechnicalLine(stringResource(R.string.plg_detail_id, id))
                            TechnicalLine(stringResource(R.string.plg_detail_version, descriptor.version))
                            descriptor.packageName?.let { TechnicalLine(stringResource(R.string.plg_detail_package, it)) }
                            descriptor.sha256Digest?.let {
                                TechnicalLine(stringResource(R.string.plg_detail_signature, it.take(16) + "…"))
                            }
                            state.lastError?.let { TechnicalLine(stringResource(R.string.plg_detail_last_error, it)) }
                        }
                    }
                }
            }
        }
    }

    if (embedded) {
        Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
            header()
            if (id == BuiltInPlugins.CLIPBOARD_HISTORY) {
                Text(
                    stringResource(R.string.plg_clipboard_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (id == BuiltInPlugins.TEXT_ACTIONS) {
                    embeds.textActions(Modifier.fillMaxSize())
                } else {
                    embeds.clipboard(Modifier.fillMaxSize())
                }
            }
            footer()
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 96.dp)) {
            header()
            when (id) {
                BuiltInPlugins.COMMAND_PALETTE -> CommandPaletteSettings(
                    paletteTrigger = paletteTrigger,
                    searchTrigger = searchTrigger,
                    actionShortcuts = actionShortcuts,
                    onSave = onSaveTriggers,
                )
                BuiltInPlugins.SUGGESTIONS -> embeds.suggestions()
                BuiltInPlugins.QUICK_CAPTURE -> QuickCaptureSettings(captureTargets, onPickCaptureFolder)
                BuiltInPlugins.USAGE_STATS -> StatisticsSettings(stats, onResetStatistics)
                BuiltInPlugins.IMAGE_SNIPPETS -> ImageSnippetsInfo()
            }
            SettingsDivider()
            footer()
        }
    }

    if (showConsent) {
        PluginConsentDialog(
            state = state,
            onDismiss = { showConsent = false },
            onAllow = { capabilities ->
                onGrantExternalConsent(id, capabilities)
                showConsent = false
            },
        )
    }
}

@Composable
private fun TechnicalLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
