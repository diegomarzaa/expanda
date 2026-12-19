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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.foundation.clickable
import dev.diego.expanda.engine.ActionDefinition
import dev.diego.expanda.engine.ActionEngine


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
    options: Map<String, String> = emptyMap(),
    onSetOption: (String, String) -> Unit = { _, _ -> },
    onResetOption: (String) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                definition.label ?: stringResource(definition.titleRes),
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

            // An edited JavaScript version replaces the native options (such as the JSON indent).
            if (ActionEngine.builtInScript(definition.id, options) == null) ActionOptionsSection(definition, options, onSetOption)
            if (ActionEngine.isReplacementAction(definition.id)) {
                BuiltInRuleSection(definition, options, onSetOption, onResetOption)
            } else {
                ExampleCard(definition, shortcut, options)
                if (definition.id in ActionEngine.SCRIPTABLE_IDS) {
                    BuiltInCodeSection(definition, options, onSetOption, onResetOption)
                }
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

/** The action's settings, one row of choices per option. */
@Composable
private fun ActionOptionsSection(
    definition: ActionDefinition,
    options: Map<String, String>,
    onSetOption: (String, String) -> Unit,
) {
    ActionEngine.optionsFor(definition.id).forEach { option ->
        val current = option.valueIn(options)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(option.titleRes), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                option.choices.forEach { choice ->
                    FilterChip(
                        selected = choice == current,
                        onClick = { onSetOption(option.key, choice) },
                        label = {
                            Text(if (choice == ActionEngine.INDENT_TAB) stringResource(R.string.act_option_tab) else choice)
                        },
                    )
                }
            }
        }
    }
}

/**
 * A fixed example: what the user types (with the shortcut highlighted) and what they get.
 * Actions that only open something have no example; their description already says it.
 */
@Composable
private fun ExampleCard(definition: ActionDefinition, shortcut: String, options: Map<String, String>) {
    val result = remember(definition.id, options) { definition.runExample(options) }
    if (result == ActionExampleResult.Opens) return
    val typed = buildAnnotatedString {
        append(definition.example.input.substringBefore('|'))
        withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)) { append(shortcut) }
        append(definition.example.input.substringAfter('|'))
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (definition.example.clipboard.isNotEmpty()) {
                ExampleLine(stringResource(R.string.act_example_clipboard), AnnotatedString(definition.example.clipboard))
            }
            ExampleLine(stringResource(R.string.act_example_you_type), typed)
            when (result) {
                is ActionExampleResult.Changes -> {
                    ExampleLine(
                        stringResource(R.string.act_example_result),
                        AnnotatedString(result.after.ifEmpty { stringResource(R.string.act_example_empty) }),
                    )
                    result.copied?.let { ExampleLine(stringResource(R.string.act_example_clipboard), AnnotatedString(it)) }
                }
                is ActionExampleResult.Copies ->
                    ExampleLine(stringResource(R.string.act_example_clipboard), AnnotatedString(result.copied))
                ActionExampleResult.Opens -> Unit
            }
        }
    }
}

@Composable
private fun ExampleLine(label: String, value: AnnotatedString) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace)
    }
}

/**
 * A built-in replacement action edited like the user's own rules. It cannot be deleted;
 * "Restore default" brings back the rule it shipped with.
 */
@Composable
private fun BuiltInRuleSection(
    definition: ActionDefinition,
    options: Map<String, String>,
    onSetOption: (String, String) -> Unit,
    onResetOption: (String) -> Unit,
) {
    val key = ActionEngine.ruleKey(definition.id)
    val current = ActionEngine.builtInRule(definition.id, options) ?: return
    val default = ActionEngine.BUILT_IN_RULES.getValue(definition.id)
    var fields by remember(definition.id, current) { mutableStateOf(ReplacementDraft.of(current)) }
    var sample by remember(definition.id) { mutableStateOf(definition.example.input.replace("|", "")) }
    val edited = key in options
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.act_rule_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        ReplacementFields(fields, { fields = it }, sample, { sample = it })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(
                onClick = {
                    onResetOption(key)
                    fields = ReplacementDraft.of(default)
                },
                enabled = edited || fields != ReplacementDraft.of(default),
            ) {
                Text(stringResource(R.string.act_rule_restore))
            }
            Button(
                onClick = {
                    val rule = fields.applyTo(default)
                    if (ReplacementDraft.of(rule) == ReplacementDraft.of(default)) onResetOption(key)
                    else onSetOption(key, rule.toJson().toString())
                },
                enabled = fields.isValid() && fields != ReplacementDraft.of(current),
            ) {
                Text(stringResource(R.string.act_rule_save))
            }
        }
    }
}

/**
 * The JavaScript equivalent of a built-in transform, to read and to change. Until the user saves
 * a change the action keeps running its native code; a saved version runs in the sandbox.
 */
@Composable
private fun BuiltInCodeSection(
    definition: ActionDefinition,
    options: Map<String, String>,
    onSetOption: (String, String) -> Unit,
    onResetOption: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val original = remember(definition.id) {
        runCatching {
            context.assets.open("builtin-scripts/${definition.id}.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }
    if (original.isEmpty()) return
    val key = ActionEngine.scriptKey(definition.id)
    val saved = ActionEngine.builtInScript(definition.id, options)
    val current = saved ?: original
    var open by remember(definition.id) { mutableStateOf(saved != null) }
    var code by remember(definition.id, current) { mutableStateOf(current) }
    var sample by remember(definition.id) { mutableStateOf(definition.example.input.replace("|", "")) }
    val runner = rememberScriptRunner()
    val preview by androidx.compose.runtime.produceState<ScriptPreview>(ScriptPreview.Idle, code, sample, open) {
        if (!open || sample.isEmpty() || code.isBlank()) {
            value = ScriptPreview.Idle
            return@produceState
        }
        kotlinx.coroutines.delay(400)
        value = ScriptPreview.Running
        value = runner.run(
            code,
            sample,
            dev.diego.expanda.engine.ScriptContext(dev.diego.expanda.engine.ActionScope.FIELD, java.util.Locale.getDefault().toLanguageTag()),
        ).fold({ ScriptPreview.Done(it) }, { ScriptPreview.Failed(it as? dev.diego.expanda.engine.ScriptException) })
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.act_code_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(
                stringResource(if (saved != null) R.string.act_code_yours else R.string.act_code_native),
                style = MaterialTheme.typography.labelMedium,
                color = if (saved != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (!open) return@Column
        Text(
            stringResource(if (saved != null) R.string.act_code_yours_hint else R.string.act_code_native_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            minLines = 6,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            isError = preview is ScriptPreview.Failed,
        )
        OutlinedTextField(
            value = sample,
            onValueChange = { sample = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.act_custom_try)) },
            minLines = 2,
        )
        PreviewCard(preview)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(
                onClick = {
                    onResetOption(key)
                    code = original
                },
                enabled = saved != null || code != original,
            ) { Text(stringResource(R.string.act_code_restore)) }
            Button(
                onClick = { if (code.trim() == original.trim()) onResetOption(key) else onSetOption(key, code) },
                enabled = code.isNotBlank() && code != current,
            ) { Text(stringResource(R.string.act_rule_save)) }
        }
    }
}
