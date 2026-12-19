package dev.diego.expanda.ui.actions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.ActionChain
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.engine.ScriptContext
import dev.diego.expanda.engine.ScriptException
import dev.diego.expanda.engine.TransformStep
import dev.diego.expanda.engine.UserActions
import dev.diego.expanda.ui.components.ExpandaSearchField
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Creates or edits an action made of steps. A test text at the top runs through the steps
 * and each step shows the text as it leaves it, so it is obvious which step does what.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChainSheet(
    initial: ActionChain,
    isNew: Boolean,
    user: UserActions,
    options: Map<String, String>,
    otherShortcuts: Collection<String>,
    onSave: (ActionChain) -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable(initial.id) { mutableStateOf(initial.name) }
    var shortcut by rememberSaveable(initial.id) { mutableStateOf(initial.shortcut) }
    var steps by rememberSaveable(initial.id) { mutableStateOf(initial.steps) }
    var scope by rememberSaveable(initial.id) { mutableStateOf(initial.scope) }
    var sample by rememberSaveable(initial.id) { mutableStateOf(initial.sample) }
    var picking by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val examples = remember { dev.diego.expanda.data.ActionExamples.chains(context) }
    val runner = rememberScriptRunner()
    val shortcutProblem = shortcutError(shortcut, otherShortcuts)
    val draft = initial.copy(name = name.trim(), shortcut = shortcut.trim(), steps = steps, scope = scope, sample = sample)

    // One preview per step: the text after it, a spinner while scripts run, or an error.
    val previews by produceState<List<ScriptPreview>>(emptyList(), steps, sample, user, options) {
        if (sample.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        delay(PREVIEW_DEBOUNCE_MS)
        val results = MutableList<ScriptPreview>(steps.size) { ScriptPreview.Running }
        value = results.toList()
        var text = sample
        for ((index, id) in steps.withIndex()) {
            val step = ActionEngine.stepFor(id, user, options)
            val outcome: ScriptPreview = when (step) {
                null -> ScriptPreview.Done(text)
                is TransformStep.Native -> step.transform(text)?.let { ScriptPreview.Done(it) } ?: ScriptPreview.Failed(null)
                is TransformStep.Script -> runner.run(step.code, text, ScriptContext(scope, Locale.getDefault().toLanguageTag()))
                    .fold({ ScriptPreview.Done(it) }, { ScriptPreview.Failed(it as? ScriptException) })
            }
            results[index] = outcome
            if (outcome !is ScriptPreview.Done) {
                for (rest in index + 1 until steps.size) results[rest] = ScriptPreview.Idle
                value = results.toList()
                break
            }
            text = outcome.text
            value = results.toList()
        }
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
                stringResource(if (isNew) R.string.act_chain_new else R.string.act_chain_edit),
                onShare = if (isNew) null else onShare,
            )
            if (isNew) {
                ExampleChipRow(examples.map { it.name }) { index ->
                    val example = examples[index]
                    name = example.name
                    steps = example.steps
                    scope = example.scope
                    sample = example.sample
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.act_name)) },
                singleLine = true,
            )
            OutlinedTextField(
                value = sample,
                onValueChange = { sample = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.act_custom_try)) },
                minLines = 2,
            )
            Column {
                Text(
                    stringResource(R.string.act_chain_steps),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (steps.isEmpty()) {
                    Text(
                        stringResource(R.string.act_chain_no_steps),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                steps.forEachIndexed { index, id ->
                    StepRow(
                        number = index + 1,
                        label = stepLabel(id, user),
                        preview = previews.getOrNull(index),
                        canMoveUp = index > 0,
                        canMoveDown = index < steps.lastIndex,
                        onMove = { delta ->
                            steps = steps.toMutableList().apply { add(index + delta, removeAt(index)) }
                        },
                        onRemove = { steps = steps.toMutableList().apply { removeAt(index) } },
                    )
                }
                TextButton(onClick = { picking = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.act_chain_add_step))
                }
            }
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

    if (picking) {
        StepPickerSheet(
            user = user,
            onPick = {
                steps = steps + it
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun StepRow(
    number: Int,
    label: String,
    preview: ScriptPreview?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.padding(top = 10.dp).size(24.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text("$number", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(top = 10.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when (preview) {
                is ScriptPreview.Done -> Text(
                    preview.text.ifEmpty { "∅" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                ScriptPreview.Running -> CircularProgressIndicator(Modifier.padding(top = 4.dp).size(14.dp), strokeWidth = 2.dp)
                is ScriptPreview.Failed -> Text(
                    scriptErrorText(preview.error).ifEmpty { stringResource(R.string.act_step_failed) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                ScriptPreview.Idle, null -> Unit
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.snp_more_options)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (canMoveUp) DropdownMenuItem(text = { Text(stringResource(R.string.act_step_up)) }, onClick = { menu = false; onMove(-1) })
                if (canMoveDown) DropdownMenuItem(text = { Text(stringResource(R.string.act_step_down)) }, onClick = { menu = false; onMove(1) })
                DropdownMenuItem(text = { Text(stringResource(R.string.act_step_remove)) }, onClick = { menu = false; onRemove() })
            }
        }
    }
}

/** Searchable list of everything that can be a step: the user's replacements and scripts first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepPickerSheet(user: UserActions, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val resources = androidx.compose.ui.platform.LocalResources.current
    var query by remember { mutableStateOf("") }
    val needle = query.trim()
    fun matches(vararg fields: String) = needle.isEmpty() || fields.any { it.contains(needle, ignoreCase = true) }
    val replacements = user.replacements.filter { matches(it.displayName, it.shortcut) }
    val scripts = user.scripts.filter { matches(it.displayName, it.shortcut) }
    val builtIns = ActionEngine.TRANSFORM_IDS.mapNotNull { id -> ActionEngine.definitions.firstOrNull { it.id == id } }
        .filter { matches(resources.getString(it.titleRes), resources.getString(it.descriptionRes)) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.act_step_pick_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            ExpandaSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.act_search),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                if (replacements.isNotEmpty()) {
                    item { PickerHeader(stringResource(R.string.act_custom_section)) }
                    items(replacements, key = { it.id }) { PickerRow(it.displayName, it.summary) { onPick(it.id) } }
                }
                if (scripts.isNotEmpty()) {
                    item { PickerHeader(stringResource(R.string.act_scripts_section)) }
                    items(scripts, key = { it.id }) { PickerRow(it.displayName, "JavaScript") { onPick(it.id) } }
                }
                builtIns.groupBy { it.category }.forEach { (category, definitions) ->
                    item(key = "h_${category.name}") { PickerHeader(stringResource(category.nameRes())) }
                    items(definitions, key = { it.id }) { definition ->
                        PickerRow(stringResource(definition.titleRes), stringResource(definition.descriptionRes)) { onPick(definition.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerHeader(title: String) {
    Text(
        title,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun PickerRow(title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        },
    )
}

private const val PREVIEW_DEBOUNCE_MS = 400L
