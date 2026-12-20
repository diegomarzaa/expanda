package dev.diego.expanda.ui.snippets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.LabelOff
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import dev.diego.expanda.R
import dev.diego.expanda.data.SnippetSortMode
import dev.diego.expanda.data.TextMatch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Compact sort control for the search field: an icon button that opens the list of sort modes. */
@Composable
internal fun SnippetSortButton(
    mode: SnippetSortMode,
    onModeChange: (SnippetSortMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                Icons.AutoMirrored.Filled.Sort,
                contentDescription = "${stringResource(R.string.snp_sort_desc)}: ${mode.label()}",
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SnippetSortMode.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label()) },
                    leadingIcon = if (option == mode) {
                        { Icon(Icons.Default.Check, null) }
                    } else null,
                    onClick = {
                        onModeChange(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun SnippetSelectionBar(
    selectedCount: Int,
    visibleCount: Int,
    enableSelected: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onToggleEnabled: () -> Unit,
    onEditCase: () -> Unit,
    onEditTags: () -> Unit,
    onDeleteTags: () -> Unit,
) {
    Surface(tonalElevation = 4.dp, shadowElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, stringResource(R.string.ui_selection_cancel))
                }
                Text(
                    pluralStringResource(R.plurals.ui_selected_count, selectedCount, selectedCount),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onSelectAll, enabled = selectedCount < visibleCount) {
                    Text(stringResource(R.string.ui_action_all))
                }
                TextButton(onClick = onDeselectAll, enabled = selectedCount > 0) {
                    Text(stringResource(R.string.ui_action_none))
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    AssistChip(
                        onClick = onDuplicate,
                        enabled = selectedCount > 0,
                        label = { Text(stringResource(R.string.ui_action_duplicate)) },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                    )
                }
                item {
                    AssistChip(
                        onClick = onToggleEnabled,
                        enabled = selectedCount > 0,
                        label = {
                            Text(
                                stringResource(
                                    if (enableSelected) R.string.ui_action_enable else R.string.ui_action_disable,
                                ),
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.PowerSettingsNew, null) },
                    )
                }
                item {
                    AssistChip(
                        onClick = onEditTags,
                        enabled = selectedCount > 0,
                        label = { Text(stringResource(R.string.ui_action_edit_tags)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, null) },
                    )
                }
                item {
                    AssistChip(
                        onClick = onEditCase,
                        enabled = selectedCount > 0,
                        label = { Text(stringResource(R.string.editor_opt_case)) },
                        leadingIcon = { Icon(Icons.Default.FormatSize, null) },
                    )
                }
                item {
                    AssistChip(
                        onClick = onDeleteTags,
                        enabled = selectedCount > 0,
                        label = { Text(stringResource(R.string.ui_action_remove_tags)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.LabelOff, null) },
                    )
                }
                item {
                    AssistChip(
                        onClick = onDelete,
                        enabled = selectedCount > 0,
                        label = { Text(stringResource(R.string.ui_action_delete)) },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun BulkTagEditorDialog(
    selected: List<TextMatch>,
    allTags: List<String>,
    onDismiss: () -> Unit,
    onApply: (add: Set<String>, remove: Set<String>) -> Unit,
) {
    var add by remember(selected) { mutableStateOf(emptySet<String>()) }
    var remove by remember(selected) { mutableStateOf(emptySet<String>()) }
    var newTag by remember { mutableStateOf("") }
    val selectedTags = selected.flatMap { it.tags }.distinctBy(String::lowercase)

    fun addNewTag() {
        val normalized = newTag.trim().removePrefix("#")
        if (normalized.isNotBlank()) add = add + normalized
        newTag = ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(pluralStringResource(R.plurals.ui_tags_edit_title, selected.size, selected.size))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.ui_tags_add), style = MaterialTheme.typography.labelLarge)
                if (allTags.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(allTags, key = { "add_$it" }) { tag ->
                            FilterChip(
                                selected = add.any { it.equals(tag, ignoreCase = true) },
                                onClick = {
                                    add = if (add.any { it.equals(tag, ignoreCase = true) }) {
                                        add.filterNot { it.equals(tag, ignoreCase = true) }.toSet()
                                    } else add + tag
                                    remove = remove.filterNot { it.equals(tag, ignoreCase = true) }.toSet()
                                },
                                label = { Text(tag) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = newTag,
                    onValueChange = { newTag = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.ui_tags_new)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addNewTag() }),
                    trailingIcon = {
                        IconButton(onClick = ::addNewTag, enabled = newTag.isNotBlank()) {
                            Icon(Icons.Default.Add, stringResource(R.string.ui_tags_add_button))
                        }
                    },
                )
                if (add.isNotEmpty()) Text(
                    stringResource(
                        R.string.ui_tags_will_add,
                        add.sortedWith(String.CASE_INSENSITIVE_ORDER).joinToString(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (selectedTags.isNotEmpty()) {
                    Text(stringResource(R.string.ui_tags_remove), style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(selectedTags, key = { "remove_$it" }) { tag ->
                            FilterChip(
                                selected = remove.any { it.equals(tag, ignoreCase = true) },
                                onClick = {
                                    remove = if (remove.any { it.equals(tag, ignoreCase = true) }) {
                                        remove.filterNot { it.equals(tag, ignoreCase = true) }.toSet()
                                    } else remove + tag
                                    add = add.filterNot { it.equals(tag, ignoreCase = true) }.toSet()
                                },
                                label = { Text(tag) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(add, remove) },
                enabled = add.isNotEmpty() || remove.isNotEmpty(),
            ) { Text(stringResource(R.string.ui_action_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
internal fun SnippetSortMode.label(): String = stringResource(
    when (this) {
        SnippetSortMode.RECENTLY_EDITED -> R.string.ui_sort_recently_edited
        SnippetSortMode.OLDEST_EDITED -> R.string.ui_sort_oldest_edited
        SnippetSortMode.NAME_ASCENDING -> R.string.ui_sort_name_asc
        SnippetSortMode.NAME_DESCENDING -> R.string.ui_sort_name_desc
        SnippetSortMode.NEWEST_CREATED -> R.string.ui_sort_newest_created
        SnippetSortMode.MOST_USED -> R.string.ui_sort_most_used
    },
)
