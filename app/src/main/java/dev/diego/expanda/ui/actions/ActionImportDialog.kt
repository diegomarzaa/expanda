package dev.diego.expanda.ui.actions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.UserActions

/**
 * Shows what a shared actions file brings before anything is saved. Scripts list their code
 * (tap to expand), because importing one means it will run on text the user types.
 */
@Composable
fun ActionImportDialog(incoming: UserActions, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.act_import_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (incoming.scripts.isNotEmpty()) {
                    Text(
                        stringResource(R.string.act_import_scripts_warning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                incoming.chains.forEach { chain ->
                    ImportLine(chain.displayName, chain.shortcut, stringResource(R.string.act_chain_title))
                }
                incoming.replacements.forEach { rule ->
                    ImportLine(rule.displayName, rule.shortcut, rule.summary)
                }
                incoming.scripts.forEach { script ->
                    var open by remember(script.id) { mutableStateOf(false) }
                    Column(Modifier.clickable(role = Role.Button) { open = !open }) {
                        ImportLine(script.displayName, script.shortcut, stringResource(R.string.act_import_show_code))
                        if (open) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            ) {
                                Text(
                                    script.code,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(8.dp).horizontalScroll(rememberScrollState()),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !incoming.isEmpty) { Text(stringResource(R.string.act_import_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun ImportLine(name: String, shortcut: String, detail: String) {
    Column {
        Text("$name  ·  $shortcut", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
