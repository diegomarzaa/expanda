package dev.diego.expanda.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.ActionDefinition
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.ui.actions.ActionDetailSheet
import dev.diego.expanda.ui.actions.ShortcutChip
import dev.diego.expanda.ui.actions.effectiveShortcut
import dev.diego.expanda.ui.actions.nameRes
import kotlinx.coroutines.launch

/**
 * Catalog of text actions as the body of the "Acciones de texto" plugin screen (no own title or toggle).
 * A compact "All" row switches every action at once, with an undo snackbar instead of a confirmation.
 * Rows show shortcut, title and a one-line example; tapping a row opens [ActionDetailSheet].
 */
@Composable
fun ActionCatalogScreen(
    enabledIds: Set<String>,
    shortcutOverrides: Map<String, String>,
    onSetEnabled: (String, Boolean) -> Unit,
    onSetAllEnabled: (Boolean) -> Unit,
    onSetShortcut: (String, String) -> Unit,
    onResetShortcut: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val allDefinitions = ActionEngine.definitions
    val shortcutOf: (ActionDefinition) -> String = { it.effectiveShortcut(shortcutOverrides) }
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val (active, inactive) = allDefinitions.partition { it.id in enabledIds }
    val selected = allDefinitions.firstOrNull { it.id == selectedId }
    val allOn = allDefinitions.isNotEmpty() && active.size == allDefinitions.size
    val noneOn = active.isEmpty()
    val toggleState = when {
        allOn -> ToggleableState.On
        noneOn -> ToggleableState.Off
        else -> ToggleableState.Indeterminate
    }

    fun setAll(enable: Boolean) {
        val previous = enabledIds
        onSetAllEnabled(enable)
        scope.launch {
            val result = snackbarHost.showSnackbar(
                message = resources.getString(if (enable) R.string.act_all_enabled else R.string.act_all_disabled),
                actionLabel = resources.getString(R.string.ui_undo),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                allDefinitions
                    .filter { (it.id in previous) != enable }
                    .forEach { onSetEnabled(it.id, it.id in previous) }
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Checkbox, onClick = { setAll(!allOn) })
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TriStateCheckbox(state = toggleState, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.act_all_actions),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
            }

            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                if (active.isNotEmpty()) {
                    item(key = "header_active") { SectionHeader(stringResource(R.string.act_group_active)) }
                    items(active, key = { "on_${it.id}" }) { definition ->
                        ActionListRow(
                            definition = definition,
                            shortcut = shortcutOf(definition),
                            enabled = true,
                            onOpen = { selectedId = definition.id },
                            onSetEnabled = { onSetEnabled(definition.id, it) },
                        )
                    }
                }
                inactive.groupBy(ActionDefinition::category).forEach { (category, definitions) ->
                    item(key = "header_${category.name}") { SectionHeader(stringResource(category.nameRes())) }
                    items(definitions, key = { "off_${it.id}" }) { definition ->
                        ActionListRow(
                            definition = definition,
                            shortcut = shortcutOf(definition),
                            enabled = false,
                            onOpen = { selectedId = definition.id },
                            onSetEnabled = { onSetEnabled(definition.id, it) },
                        )
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHost,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        )
    }

    selected?.let { definition ->
        ActionDetailSheet(
            definition = definition,
            shortcut = shortcutOf(definition),
            enabled = definition.id in enabledIds,
            enabledIds = enabledIds,
            shortcutOverrides = shortcutOverrides,
            otherShortcuts = allDefinitions.filter { it.id != definition.id }.map(shortcutOf),
            onSetEnabled = { onSetEnabled(definition.id, it) },
            onSaveShortcut = { onSetShortcut(definition.id, it) },
            onResetShortcut = { onResetShortcut(definition.id) },
            onDismiss = { selectedId = null },
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ActionListRow(
    definition: ActionDefinition,
    shortcut: String,
    enabled: Boolean,
    onOpen: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
) {
    val example = definition.example
    val input = example.input.substringBefore('|').replace("\n", " / ")
    val output = example.output.replace("\n", " / ").ifEmpty { stringResource(R.string.act_example_empty) }
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpen),
        leadingContent = { ShortcutChip(shortcut) },
        headlineContent = {
            Text(stringResource(definition.titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                stringResource(R.string.act_example_format, input, output),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        },
        trailingContent = { Switch(checked = enabled, onCheckedChange = onSetEnabled) },
    )
}
