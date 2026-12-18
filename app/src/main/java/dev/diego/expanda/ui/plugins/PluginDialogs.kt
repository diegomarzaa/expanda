package dev.diego.expanda.ui.plugins

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.plugin.PluginCapability
import dev.diego.expanda.plugin.PluginRuntimeState

/** Asks an external plugin which of its declared capabilities the user allows. Technical data stays folded. */
@Composable
internal fun PluginConsentDialog(
    state: PluginRuntimeState,
    onDismiss: () -> Unit,
    onAllow: (Set<PluginCapability>) -> Unit,
) {
    val descriptor = state.descriptor
    val name = descriptor.name
    var chosen by remember(descriptor.id) { mutableStateOf(descriptor.capabilities) }
    var showTechnical by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Security, contentDescription = null) },
        title = { Text(stringResource(R.string.plg_consent_title, name)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(stringResource(R.string.plg_consent_intro), style = MaterialTheme.typography.bodyMedium)
                descriptor.capabilities.forEach { capability ->
                    val selected = capability in chosen
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = selected,
                                role = Role.Checkbox,
                                onValueChange = { checked ->
                                    chosen = if (checked) chosen + capability else chosen - capability
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = selected, onCheckedChange = null)
                        Text(
                            stringResource(capabilityRes(capability)),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                TextButton(
                    onClick = { showTechnical = !showTechnical },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.plg_detail_technical))
                }
                if (showTechnical) {
                    Text(
                        text = stringResource(R.string.plg_detail_package, descriptor.packageName.orEmpty()) + "\n" +
                            stringResource(
                                R.string.plg_detail_signature,
                                descriptor.sha256Digest?.take(16).orEmpty() + "…",
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = chosen.isNotEmpty(),
                onClick = { onAllow(chosen) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.plg_consent_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
