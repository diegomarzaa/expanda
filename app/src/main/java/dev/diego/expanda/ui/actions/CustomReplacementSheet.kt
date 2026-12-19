package dev.diego.expanda.ui.actions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.CustomReplacement

/**
 * Creates or edits one find-and-replace action. The preview runs the rule on a sample the user
 * can change, so a regex can be checked before it ever touches a real text field.
 * [otherShortcuts] holds every shortcut in use by other actions, to reject duplicates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomReplacementSheet(
    initial: CustomReplacement,
    isNew: Boolean,
    otherShortcuts: Collection<String>,
    onSave: (CustomReplacement) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onShare: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var fields by remember(initial.id) { mutableStateOf(ReplacementDraft.of(initial)) }
    var shortcut by rememberSaveable(initial.id) { mutableStateOf(initial.shortcut) }
    var name by rememberSaveable(initial.id) { mutableStateOf(initial.name) }
    var sample by rememberSaveable(initial.id) { mutableStateOf("") }
    var scope by rememberSaveable(initial.id) { mutableStateOf(initial.scope) }

    val draft = fields.applyTo(initial).copy(name = name.trim(), shortcut = shortcut.trim(), scope = scope)
    val normalizedShortcut = shortcut.trim()
    val shortcutError = when {
        normalizedShortcut.isEmpty() -> stringResource(R.string.act_shortcut_error_empty)
        normalizedShortcut.any(Char::isWhitespace) -> stringResource(R.string.act_shortcut_error_spaces)
        normalizedShortcut in otherShortcuts -> stringResource(R.string.act_shortcut_error_duplicate)
        else -> null
    }
    val canSave = fields.isValid() && shortcutError == null
    val resources = androidx.compose.ui.platform.LocalResources.current

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EditorTitle(
                stringResource(if (isNew) R.string.act_custom_new else R.string.act_custom_edit),
                onShare = if (isNew) null else onShare,
            )
            if (isNew) {
                ReplacementPresetRow { preset ->
                    fields = preset.draft
                    name = resources.getString(preset.nameRes)
                    sample = preset.sample
                }
            }
            ReplacementFields(fields, { fields = it }, sample, { sample = it })
            ScopeChips(scope) { scope = it }

            OutlinedTextField(
                value = shortcut,
                onValueChange = { shortcut = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.act_shortcut_label)) },
                supportingText = { Text(shortcutError ?: stringResource(R.string.act_custom_shortcut_hint)) },
                isError = shortcutError != null,
                singleLine = true,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.act_custom_name)) },
                placeholder = { Text(draft.displayName) },
                singleLine = true,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (isNew) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                } else {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.act_custom_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                Button(onClick = { onSave(draft) }, enabled = canSave) {
                    Text(stringResource(R.string.act_save))
                }
            }
        }
    }
}
