package dev.diego.expanda.ui.actions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.ScriptContext
import dev.diego.expanda.engine.ScriptException
import dev.diego.expanda.engine.UserScript
import kotlinx.coroutines.delay
import java.util.Locale

/** What the script editor's preview shows. */
internal sealed interface ScriptPreview {
    data object Idle : ScriptPreview
    data object Running : ScriptPreview
    data class Done(val text: String) : ScriptPreview
    data class Failed(val error: ScriptException?) : ScriptPreview
}

/**
 * Creates or edits a JavaScript action: name, shortcut, scope, the code, and a live run on a
 * test text, so mistakes show up here and not in another app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptSheet(
    initial: UserScript,
    isNew: Boolean,
    otherShortcuts: Collection<String>,
    onSave: (UserScript) -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable(initial.id) { mutableStateOf(initial.name) }
    var shortcut by rememberSaveable(initial.id) { mutableStateOf(initial.shortcut) }
    var code by rememberSaveable(initial.id) { mutableStateOf(initial.code) }
    var scope by rememberSaveable(initial.id) { mutableStateOf(initial.scope) }
    var sample by rememberSaveable(initial.id) { mutableStateOf(initial.sample) }
    val runner = rememberScriptRunner()
    val context = androidx.compose.ui.platform.LocalContext.current
    val examples = androidx.compose.runtime.remember { dev.diego.expanda.data.ActionExamples.scripts(context) }
    val shortcutProblem = shortcutError(shortcut, otherShortcuts)
    val draft = initial.copy(name = name.trim(), shortcut = shortcut.trim(), code = code, scope = scope, sample = sample)

    val preview by produceState<ScriptPreview>(ScriptPreview.Idle, code, sample, scope) {
        if (sample.isEmpty() || code.isBlank()) {
            value = ScriptPreview.Idle
            return@produceState
        }
        delay(PREVIEW_DEBOUNCE_MS)
        value = ScriptPreview.Running
        val result = runner.run(code, sample, ScriptContext(scope, Locale.getDefault().toLanguageTag()))
        value = result.fold({ ScriptPreview.Done(it) }, { ScriptPreview.Failed(it as? ScriptException) })
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EditorTitle(
                stringResource(if (isNew) R.string.act_script_new else R.string.act_script_edit),
                onShare = if (isNew) null else onShare,
            )
            if (isNew) {
                ExampleChipRow(examples.map { it.name }) { index ->
                    val example = examples[index]
                    name = example.name
                    code = example.code
                    scope = example.scope
                    sample = example.sample
                }
            }
            if (!runner.isSupported) {
                Text(
                    stringResource(R.string.act_script_unavailable),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.act_name)) },
                singleLine = true,
            )
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.act_script_code)) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                minLines = 6,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
                supportingText = { Text(stringResource(R.string.act_script_help)) },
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
            ScopeChips(scope) { scope = it }
            ShortcutField(shortcut, { shortcut = it }, shortcutProblem)
            EditorButtons(
                isNew = isNew,
                canSave = draft.isValid() && shortcutProblem == null,
                onDismiss = onDismiss,
                onDelete = onDelete,
                onSave = { onSave(draft) },
            )
        }
    }
}

/** The result of a test run, a spinner while it runs, or the error in red. */
@Composable
internal fun PreviewCard(preview: ScriptPreview) {
    if (preview == ScriptPreview.Idle) return
    val failed = preview is ScriptPreview.Failed
    Surface(
        color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            when (preview) {
                ScriptPreview.Running -> {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.act_script_running), style = MaterialTheme.typography.bodyMedium)
                }
                is ScriptPreview.Done -> Text(
                    preview.text.ifEmpty { "∅" },
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                )
                is ScriptPreview.Failed -> Text(
                    scriptErrorText(preview.error),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
                ScriptPreview.Idle -> Unit
            }
        }
    }
}

private const val PREVIEW_DEBOUNCE_MS = 400L
