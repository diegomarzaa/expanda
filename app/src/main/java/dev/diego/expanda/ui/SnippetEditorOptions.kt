package dev.diego.expanda.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AlignHorizontalLeft
import androidx.compose.material.icons.automirrored.filled.AlignHorizontalRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Filter1
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.TemplateSelectionMode
import dev.diego.expanda.data.UppercaseStyle

internal fun hasMultipleConfiguredReplacements(replacements: List<String>): Boolean =
    replacements.count(String::isNotBlank) > 1

/** "Cuándo se activa": immediate or after a separator, separators and word limits. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActivationPanel(
    immediate: Boolean,
    onImmediateChanged: (Boolean) -> Unit,
    delimiters: String,
    onDelimitersChanged: (String) -> Unit,
    leftWord: Boolean,
    onLeftWordChanged: (Boolean) -> Unit,
    rightWord: Boolean,
    onRightWordChanged: (Boolean) -> Unit,
) {
    val options = listOf(
        Pair(true, R.string.editor_opt_instant),
        Pair(false, R.string.editor_opt_after_separator),
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, labelRes) ->
            SegmentedButton(
                selected = immediate == value,
                onClick = { onImmediateChanged(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                label = { Text(stringResource(labelRes), maxLines = 1) },
            )
        }
    }
    if (!immediate) {
        OutlinedTextField(
            value = delimiters,
            onValueChange = onDelimitersChanged,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.editor_opt_separators)) },
            minLines = 1,
            maxLines = 2,
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = leftWord,
            onClick = { onLeftWordChanged(!leftWord) },
            label = { Text(stringResource(R.string.editor_opt_word_start)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.AlignHorizontalLeft, null, Modifier.size(18.dp)) },
        )
        FilterChip(
            selected = rightWord,
            onClick = { onRightWordChanged(!rightWord) },
            label = { Text(stringResource(R.string.editor_opt_word_end)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.AlignHorizontalRight, null, Modifier.size(18.dp)) },
        )
    }
}

/** "Otros triggers": extra words that also expand this snippet, one per line. */
@Composable
internal fun OtherTriggersPanel(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_opt_other_triggers)) },
        placeholder = { Text(stringResource(R.string.editor_opt_other_triggers_help)) },
        minLines = 3,
    )
}

/** "Mayúsculas": exact, any capitals, or copy the capitals the user typed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CasePanel(
    caseSensitive: Boolean,
    propagateCase: Boolean,
    onCaseModeChanged: (caseSensitive: Boolean, propagateCase: Boolean) -> Unit,
    uppercaseStyle: UppercaseStyle,
    onUppercaseStyleChanged: (UppercaseStyle) -> Unit,
) {
    val modes = listOf(
        Triple(true, false, R.string.editor_case_exact),
        Triple(false, false, R.string.editor_case_any),
        Triple(false, true, R.string.editor_case_copy),
    )
    modes.forEach { (sensitive, propagate, labelRes) ->
        val selected = caseSensitive == sensitive && propagateCase == propagate
        ListItem(
            modifier = Modifier.clickable(
                role = Role.RadioButton,
                onClick = { onCaseModeChanged(sensitive, propagate) },
            ),
            headlineContent = { Text(stringResource(labelRes)) },
            leadingContent = { RadioButton(selected = selected, onClick = null) },
        )
    }
    if (propagateCase) {
        EditorPanelSection(stringResource(R.string.editor_uppercase_style)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UppercaseStyle.entries.forEach { style ->
                    FilterChip(
                        selected = uppercaseStyle == style,
                        onClick = { onUppercaseStyleChanged(style) },
                        label = { Text(stringResource(uppercaseLabel(style))) },
                    )
                }
            }
        }
    }
}

/** "Apps": everywhere, only in the chosen apps, or everywhere except the chosen apps. */
@Composable
internal fun AppsPanel(
    includedAppCount: Int,
    excludedAppCount: Int,
    onClearAppScope: () -> Unit,
    onOpenIncludedApps: () -> Unit,
    onOpenExcludedApps: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(role = Role.RadioButton, onClick = onClearAppScope),
        headlineContent = { Text(stringResource(R.string.editor_scope_all)) },
        leadingContent = { RadioButton(selected = includedAppCount == 0 && excludedAppCount == 0, onClick = null) },
    )
    ListItem(
        modifier = Modifier.clickable(role = Role.RadioButton, onClick = onOpenIncludedApps),
        headlineContent = { Text(stringResource(R.string.editor_scope_only)) },
        supportingContent = {
            if (includedAppCount > 0) Text(stringResource(R.string.editor_scope_count_only, includedAppCount))
        },
        leadingContent = { RadioButton(selected = includedAppCount > 0, onClick = null) },
    )
    ListItem(
        modifier = Modifier.clickable(role = Role.RadioButton, onClick = onOpenExcludedApps),
        headlineContent = { Text(stringResource(R.string.editor_scope_except)) },
        supportingContent = {
            if (excludedAppCount > 0) Text(stringResource(R.string.editor_scope_count_except, excludedAppCount))
        },
        leadingContent = { RadioButton(selected = excludedAppCount > 0, onClick = null) },
    )
}

/** "Textos alternativos": several texts for one snippet, and how one of them is picked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VariantsPanel(
    replacements: List<TextFieldValue>,
    visualTransformation: VisualTransformation,
    showSelection: Boolean,
    selectionMode: TemplateSelectionMode,
    onSelectionModeChanged: (TemplateSelectionMode) -> Unit,
    onReplacementChanged: (Int, TextFieldValue) -> Unit,
    onReplacementFocused: (Int) -> Unit,
    onRemoveReplacement: (Int) -> Unit,
    onAddReplacement: () -> Unit,
) {
    // Index 0 is the main text, edited in the editor body; only the alternatives are listed here.
    for (index in 1 until replacements.size) {
        TemplateTextField(
            value = replacements[index],
            onValueChange = { onReplacementChanged(index, it) },
            label = stringResource(R.string.editor_replacement_option, index + 1),
            visualTransformation = visualTransformation,
            minLines = 2,
            onFocused = { onReplacementFocused(index) },
            trailingIcon = {
                IconButton(onClick = { onRemoveReplacement(index) }) {
                    Icon(Icons.Default.Delete, stringResource(R.string.editor_remove_replacement))
                }
            },
        )
    }
    TextButton(onClick = onAddReplacement) {
        Icon(Icons.Default.Add, null)
        Text(stringResource(R.string.editor_add_replacement), modifier = Modifier.padding(start = 4.dp))
    }
    if (showSelection) {
        EditorPanelSection(stringResource(R.string.editor_pick_title)) {
            val options = listOf(
                SelectionOption(TemplateSelectionMode.FIRST, R.string.editor_pick_first, R.string.editor_pick_first_help, Icons.Default.Filter1),
                SelectionOption(TemplateSelectionMode.RANDOM, R.string.editor_pick_random, R.string.editor_pick_random_help, Icons.Default.Shuffle),
                SelectionOption(TemplateSelectionMode.SEQUENTIAL, R.string.editor_pick_sequential, R.string.editor_pick_sequential_help, Icons.Default.Repeat),
                SelectionOption(TemplateSelectionMode.MANUAL, R.string.editor_pick_manual, R.string.editor_pick_manual_help, Icons.Default.TouchApp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    FilterChip(
                        selected = selectionMode == option.mode,
                        onClick = { onSelectionModeChanged(option.mode) },
                        label = { Text(stringResource(option.labelRes)) },
                        leadingIcon = { Icon(option.icon, null, Modifier.size(18.dp)) },
                    )
                }
            }
            Text(
                stringResource(options.first { it.mode == selectionMode }.helpRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun uppercaseLabel(style: UppercaseStyle): Int = when (style) {
    UppercaseStyle.CAPITALIZE -> R.string.editor_upper_first
    UppercaseStyle.CAPITALIZE_WORDS -> R.string.editor_upper_words
    UppercaseStyle.UPPERCASE -> R.string.editor_upper_all
}

private data class SelectionOption(
    val mode: TemplateSelectionMode,
    val labelRes: Int,
    val helpRes: Int,
    val icon: ImageVector,
)
