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
import dev.diego.expanda.engine.ActionChain
import dev.diego.expanda.engine.CustomReplacement
import dev.diego.expanda.engine.UserActions
import dev.diego.expanda.engine.UserScript
import dev.diego.expanda.ui.actions.ChainSheet
import dev.diego.expanda.ui.actions.ScriptSheet
import dev.diego.expanda.ui.actions.labelRes
import dev.diego.expanda.ui.actions.stepLabel
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import dev.diego.expanda.ui.actions.CustomReplacementSheet
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import dev.diego.expanda.ui.actions.ActionDetailSheet
import dev.diego.expanda.ui.actions.ShortcutChip
import dev.diego.expanda.ui.actions.effectiveShortcut
import dev.diego.expanda.ui.actions.exampleLine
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
    userActions: UserActions = UserActions.EMPTY,
    onSaveCustom: (CustomReplacement) -> Unit = {},
    onSaveScript: (UserScript) -> Unit = {},
    onSaveChain: (ActionChain) -> Unit = {},
    onDeleteUserAction: (String) -> Unit = {},
    scriptsConsented: () -> Boolean = { true },
    onConsentScripts: () -> Unit = {},
    onShareActions: (ids: List<String>, name: String) -> Unit = { _, _ -> },
    onImportActions: () -> Unit = {},
    actionOptions: Map<String, String> = emptyMap(),
    onSetOption: (String, String) -> Unit = { _, _ -> },
    onResetOption: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val allDefinitions = ActionEngine.definitions
    val shortcutOf: (ActionDefinition) -> String = { it.effectiveShortcut(shortcutOverrides) }
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val customReplacements = userActions.replacements
    // Id of the replacement being edited; NEW_CUSTOM while creating one.
    var editingCustomId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingScriptId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingChainId by rememberSaveable { mutableStateOf<String?>(null) }
    var askScriptConsent by remember { mutableStateOf(false) }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val needle = query.trim()
    fun matches(vararg fields: String?) = needle.isEmpty() || fields.any { it?.contains(needle, ignoreCase = true) == true }
    val visibleCustom = customReplacements.filter { matches(it.displayName, it.shortcut, it.find, it.replace) }
    val visibleScripts = userActions.scripts.filter { matches(it.displayName, it.shortcut, it.code) }
    val visibleChains = userActions.chains.filter { matches(it.displayName, it.shortcut) }
    fun shortcutsExcept(id: String) = allDefinitions.filter { it.id != id }.map(shortcutOf) +
        userActions.replacements.filter { it.id != id }.map { it.shortcut } +
        userActions.scripts.filter { it.id != id }.map { it.shortcut } +
        userActions.chains.filter { it.id != id }.map { it.shortcut }
    fun share(id: String, name: String) = onShareActions(listOf(id), name)
    /** Deletes at once, or asks first when chains use [id]. */
    fun requestDelete(id: String) {
        if (userActions.chainsUsing(id).isEmpty()) {
            onDeleteUserAction(id)
            editingCustomId = null
            editingScriptId = null
            editingChainId = null
        } else {
            confirmDeleteId = id
        }
    }
    fun newScript() {
        if (scriptsConsented()) editingScriptId = NEW_CUSTOM else askScriptConsent = true
    }
    val visibleDefinitions = allDefinitions.filter {
        matches(it.label ?: resources.getString(it.titleRes), resources.getString(it.descriptionRes), shortcutOf(it), it.id)
    }
    val active = allDefinitions.filter { it.id in enabledIds }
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
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dev.diego.expanda.ui.components.ExpandaSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.act_search),
                    modifier = Modifier.weight(1f),
                )
                Box {
                    var menuOpen by remember { mutableStateOf(false) }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.snp_more_options))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.act_import)) },
                            onClick = {
                                menuOpen = false
                                onImportActions()
                            },
                        )
                        if (!userActions.isEmpty) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.act_share_all)) },
                                onClick = {
                                    menuOpen = false
                                    onShareActions(
                                        userActions.replacements.map { it.id } + userActions.scripts.map { it.id } +
                                            userActions.chains.map { it.id },
                                        resources.getString(R.string.act_share_all_file),
                                    )
                                },
                            )
                        }
                    }
                }
            }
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
                if (needle.isEmpty() || visibleChains.isNotEmpty()) {
                    item(key = "header_chains") { SectionHeader(stringResource(R.string.act_chains_section)) }
                }
                items(visibleChains, key = { it.id }) { chain ->
                    UserActionRow(
                        shortcut = chain.shortcut,
                        title = chain.displayName,
                        summary = chain.steps.map { stepLabel(it, userActions) }.joinToString(" → "),
                        enabled = chain.enabled,
                        onOpen = { editingChainId = chain.id },
                        onSetEnabled = { onSaveChain(chain.copy(enabled = it)) },
                    )
                }
                if (needle.isEmpty()) item(key = "add_chain") {
                    AddRow(
                        title = stringResource(R.string.act_chain_add),
                        hint = stringResource(R.string.act_chain_add_hint).takeIf { userActions.chains.isEmpty() },
                        onClick = { editingChainId = NEW_CUSTOM },
                    )
                }
                if (needle.isEmpty() || visibleCustom.isNotEmpty()) {
                    item(key = "header_custom") { SectionHeader(stringResource(R.string.act_custom_section)) }
                }
                items(visibleCustom, key = { it.id }) { rule ->
                    CustomReplacementRow(
                        rule = rule,
                        onOpen = { editingCustomId = rule.id },
                        onSetEnabled = { onSaveCustom(rule.copy(enabled = it)) },
                    )
                }
                if (needle.isEmpty()) item(key = "add_custom") {
                    ListItem(
                        modifier = Modifier.clickable(role = Role.Button) { editingCustomId = NEW_CUSTOM },
                        leadingContent = { Icon(Icons.Default.Add, contentDescription = null) },
                        headlineContent = { Text(stringResource(R.string.act_custom_add)) },
                        supportingContent = if (customReplacements.isEmpty()) {
                            { Text(stringResource(R.string.act_custom_add_hint), style = MaterialTheme.typography.bodySmall) }
                        } else {
                            null
                        },
                    )
                }
                if (needle.isEmpty() || visibleScripts.isNotEmpty()) {
                    item(key = "header_scripts") { SectionHeader(stringResource(R.string.act_scripts_section)) }
                }
                items(visibleScripts, key = { it.id }) { script ->
                    UserActionRow(
                        shortcut = script.shortcut,
                        title = script.displayName,
                        summary = "JavaScript · " + stringResource(script.scope.labelRes),
                        enabled = script.enabled,
                        onOpen = { editingScriptId = script.id },
                        onSetEnabled = { onSaveScript(script.copy(enabled = it)) },
                    )
                }
                if (needle.isEmpty()) item(key = "add_script") {
                    AddRow(
                        title = stringResource(R.string.act_script_add),
                        hint = stringResource(R.string.act_script_add_hint).takeIf { userActions.scripts.isEmpty() },
                        onClick = ::newScript,
                    )
                }
                // Actions stay in their category whether they are on or off.
                visibleDefinitions.groupBy(ActionDefinition::category).forEach { (category, definitions) ->
                    item(key = "header_${category.name}") { SectionHeader(stringResource(category.nameRes())) }
                    items(definitions, key = { it.id }) { definition ->
                        ActionListRow(
                            definition = definition,
                            shortcut = shortcutOf(definition),
                            enabled = definition.id in enabledIds,
                            options = actionOptions,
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

    editingCustomId?.let { editingId ->
        val existing = customReplacements.firstOrNull { it.id == editingId }
        val taken = shortcutsExcept(editingId)
        val initial = existing ?: remember(editingId) {
            CustomReplacement(shortcut = CustomReplacement.suggestShortcut(taken))
        }
        CustomReplacementSheet(
            initial = initial,
            isNew = existing == null,
            otherShortcuts = taken,
            onSave = {
                onSaveCustom(it)
                editingCustomId = null
            },
            onDelete = { requestDelete(editingId) },
            onDismiss = { editingCustomId = null },
            onShare = { share(editingId, initial.displayName) },
        )
    }

    editingScriptId?.let { editingId ->
        val existing = userActions.script(editingId)
        val taken = shortcutsExcept(editingId)
        val initial = existing ?: remember(editingId) {
            dev.diego.expanda.data.ActionExamples.scripts(context).first().let {
                UserScript(name = it.name, code = it.code, scope = it.scope, sample = it.sample, shortcut = UserActions.suggestShortcut(",j", taken))
            }
        }
        ScriptSheet(
            initial = initial,
            isNew = existing == null,
            otherShortcuts = taken,
            onSave = {
                onSaveScript(it)
                editingScriptId = null
            },
            onDelete = { requestDelete(editingId) },
            onShare = { share(editingId, initial.displayName) },
            onDismiss = { editingScriptId = null },
        )
    }

    editingChainId?.let { editingId ->
        val existing = userActions.chain(editingId)
        val taken = shortcutsExcept(editingId)
        val initial = existing ?: remember(editingId) {
            dev.diego.expanda.data.ActionExamples.chains(context).first().let {
                ActionChain(name = it.name, steps = it.steps, scope = it.scope, sample = it.sample, shortcut = UserActions.suggestShortcut(",a", taken))
            }
        }
        ChainSheet(
            initial = initial,
            isNew = existing == null,
            user = userActions,
            options = actionOptions,
            otherShortcuts = taken,
            onSave = {
                onSaveChain(it)
                editingChainId = null
            },
            onDelete = { requestDelete(editingId) },
            onShare = { share(editingId, initial.displayName) },
            onDismiss = { editingChainId = null },
        )
    }

    if (askScriptConsent) {
        AlertDialog(
            onDismissRequest = { askScriptConsent = false },
            title = { Text(stringResource(R.string.act_script_consent_title)) },
            text = { Text(stringResource(R.string.act_script_consent_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onConsentScripts()
                    askScriptConsent = false
                    editingScriptId = NEW_CUSTOM
                }) { Text(stringResource(R.string.act_script_consent_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { askScriptConsent = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    confirmDeleteId?.let { id ->
        val name = userActions.replacement(id)?.displayName ?: userActions.script(id)?.displayName ?: ""
        AlertDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = { Text(stringResource(R.string.act_delete_used_title, name)) },
            text = {
                Text(stringResource(R.string.act_delete_used_body, userActions.chainsUsing(id).joinToString { it.displayName }))
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteUserAction(id)
                    confirmDeleteId = null
                    editingCustomId = null
                    editingScriptId = null
                }) { Text(stringResource(R.string.act_custom_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteId = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    selected?.let { definition ->
        ActionDetailSheet(
            definition = definition,
            shortcut = shortcutOf(definition),
            enabled = definition.id in enabledIds,
            enabledIds = enabledIds,
            shortcutOverrides = shortcutOverrides,
            otherShortcuts = shortcutsExcept(definition.id),
            onSetEnabled = { onSetEnabled(definition.id, it) },
            onSaveShortcut = { onSetShortcut(definition.id, it) },
            onResetShortcut = { onResetShortcut(definition.id) },
            onDismiss = { selectedId = null },
            options = actionOptions,
            onSetOption = onSetOption,
            onResetOption = onResetOption,
        )
    }
}

private const val NEW_CUSTOM = "new"

@Composable
private fun UserActionRow(
    shortcut: String,
    title: String,
    summary: String,
    enabled: Boolean,
    onOpen: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpen),
        leadingContent = { ShortcutChip(shortcut) },
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        },
        trailingContent = { Switch(checked = enabled, onCheckedChange = onSetEnabled) },
    )
}

@Composable
private fun AddRow(title: String, hint: String?, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        leadingContent = { Icon(Icons.Default.Add, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = hint?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
    )
}

@Composable
private fun CustomReplacementRow(
    rule: CustomReplacement,
    onOpen: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
) {
    val broken = rule.validationError() != null
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpen),
        leadingContent = { ShortcutChip(rule.shortcut) },
        headlineContent = { Text(rule.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                when {
                    broken -> stringResource(R.string.act_custom_broken)
                    rule.regex -> stringResource(R.string.act_custom_regex_summary, rule.find, rule.replace)
                    else -> stringResource(R.string.act_example_format, rule.find, rule.replace)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = if (broken) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = { Switch(checked = rule.enabled, onCheckedChange = onSetEnabled) },
    )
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
    options: Map<String, String>,
    onOpen: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpen),
        leadingContent = { ShortcutChip(shortcut) },
        headlineContent = {
            Text(stringResource(definition.titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            // Replacement actions show their rule, which the user may have edited.
            val rule = ActionEngine.builtInRule(definition.id, options)
            Text(
                when {
                    ActionEngine.builtInScript(definition.id, options) != null -> stringResource(R.string.act_code_yours_summary)
                    rule == null -> definition.exampleLine(options)
                    rule.regex -> stringResource(R.string.act_custom_regex_summary, rule.find, rule.replace)
                    else -> rule.summary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        },
        trailingContent = { Switch(checked = enabled, onCheckedChange = onSetEnabled) },
    )
}
