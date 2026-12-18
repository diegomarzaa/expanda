package dev.diego.expanda.ui.actions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.ActionContext
import dev.diego.expanda.engine.ActionDefinition
import dev.diego.expanda.engine.ActionEngine

private val sheetEngine = ActionEngine()

/**
 * Detail of one action: what it does, a live try-it field, the enable switch and the shortcut editor.
 * [otherShortcuts] are the shortcuts of every other action, used to reject duplicates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionDetailSheet(
    definition: ActionDefinition,
    shortcut: String,
    enabled: Boolean,
    enabledIds: Set<String>,
    shortcutOverrides: Map<String, String>,
    otherShortcuts: Collection<String>,
    onSetEnabled: (Boolean) -> Unit,
    onSaveShortcut: (String) -> Unit,
    onResetShortcut: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tryText by rememberSaveable(definition.id) {
        mutableStateOf(definition.example.input.replace("|", shortcut))
    }
    var draft by remember(definition.id, shortcut) { mutableStateOf(shortcut) }
    val normalized = draft.trim()
    val error = when {
        normalized.isEmpty() -> stringResource(R.string.act_shortcut_error_empty)
        normalized.any(Char::isWhitespace) -> stringResource(R.string.act_shortcut_error_spaces)
        normalized in otherShortcuts -> stringResource(R.string.act_shortcut_error_duplicate)
        else -> null
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(definition.titleRes),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(definition.descriptionRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShortcutChip(shortcut)
                if (definition.supportsSelectedText) {
                    Icon(
                        Icons.Default.TouchApp,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.act_also_selected),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.act_enabled_label),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = enabled, onCheckedChange = onSetEnabled)
            }

            OutlinedTextField(
                value = tryText,
                onValueChange = { tryText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.act_try_hint)) },
                singleLine = true,
            )
            if (tryText.isNotBlank()) {
                val outcome = sheetEngine.execute(ActionContext(tryText, tryText.length), enabledIds + definition.id, shortcutOverrides)
                Text(
                    if (outcome == null) {
                        stringResource(R.string.act_try_no_match)
                    } else {
                        ActionEngine.preview(outcome).ifEmpty { stringResource(R.string.act_example_empty) }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = if (outcome != null) FontFamily.Monospace else null,
                    color = if (outcome != null) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Text(
                stringResource(R.string.act_edit_shortcut_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.act_shortcut_label)) },
                supportingText = {
                    Text(error ?: stringResource(R.string.act_shortcut_default, definition.shortcut))
                },
                isError = error != null,
                singleLine = true,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onResetShortcut, enabled = shortcut != definition.shortcut) {
                    Text(stringResource(R.string.act_shortcut_restore))
                }
                Button(
                    onClick = { onSaveShortcut(normalized) },
                    enabled = error == null && normalized != shortcut,
                ) {
                    Text(stringResource(R.string.act_save))
                }
            }
        }
    }
}
