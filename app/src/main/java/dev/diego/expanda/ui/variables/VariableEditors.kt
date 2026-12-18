package dev.diego.expanda.ui.variables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.engine.UuidFormat
import dev.diego.expanda.engine.VariableDraft

private val ALPHABET_LETTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
private val ALPHABET_NUMBERS = "0123456789"

@Composable
internal fun TextBody(draft: VariableDraft, onChange: (VariableDraft) -> Unit) {
    OutlinedTextField(
        value = draft.text,
        onValueChange = { onChange(draft.copy(text = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_text_label)) },
        placeholder = { Text(stringResource(R.string.editor_text_placeholder)) },
        supportingText = { HelperText(stringResource(R.string.editor_text_help)) },
        minLines = 3,
    )
}

@Composable
internal fun RandomBody(draft: VariableDraft, onChange: (VariableDraft) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !draft.randomFromList,
            onClick = { onChange(draft.copy(randomFromList = false)) },
            label = { Text(stringResource(R.string.editor_random_text_mode)) },
        )
        FilterChip(
            selected = draft.randomFromList,
            onClick = { onChange(draft.copy(randomFromList = true)) },
            label = { Text(stringResource(R.string.editor_random_choice_mode)) },
        )
    }
    if (draft.randomFromList) {
        HelperText(stringResource(R.string.editor_random_choice_help))
        StringListEditor(
            items = draft.randomChoices,
            onItemsChanged = { onChange(draft.copy(randomChoices = it)) },
            placeholder = stringResource(R.string.editor_option_placeholder),
            addLabel = stringResource(R.string.editor_add_option),
        )
    } else {
        LengthField(
            value = draft.randomLength,
            onValue = { onChange(draft.copy(randomLength = it.coerceIn(1, VariableDraft.MAX_RANDOM_LENGTH))) },
        )
        SectionTitle(stringResource(R.string.editor_random_characters))
        val presets = listOf(
            stringResource(R.string.editor_random_letters) to ALPHABET_LETTERS,
            stringResource(R.string.editor_random_numbers) to ALPHABET_NUMBERS,
            stringResource(R.string.editor_random_letters_numbers) to VariableDraft.ALPHANUMERIC,
        )
        var customSelected by remember {
            mutableStateOf(presets.none { it.second == draft.randomAlphabet })
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(presets) { (label, alphabet) ->
                FilterChip(
                    selected = !customSelected && draft.randomAlphabet == alphabet,
                    onClick = {
                        customSelected = false
                        onChange(draft.copy(randomAlphabet = alphabet))
                    },
                    label = { Text(label) },
                )
            }
            item {
                FilterChip(
                    selected = customSelected,
                    onClick = { customSelected = true },
                    label = { Text(stringResource(R.string.editor_random_custom)) },
                )
            }
        }
        if (customSelected) {
            OutlinedTextField(
                value = draft.randomAlphabet,
                onValueChange = { onChange(draft.copy(randomAlphabet = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.editor_random_characters)) },
                supportingText = { HelperText(stringResource(R.string.editor_random_custom_help)) },
                singleLine = true,
            )
        }
    }
}

@Composable
internal fun MatchBody(
    draft: VariableDraft,
    snippets: List<TextMatch>,
    onChange: (VariableDraft) -> Unit,
) {
    if (snippets.isEmpty()) {
        HelperText(stringResource(R.string.editor_match_none))
    } else {
        SectionTitle(stringResource(R.string.editor_match_pick))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(snippets.take(20)) { match ->
                FilterChip(
                    selected = draft.matchTrigger == match.trigger,
                    onClick = { onChange(draft.copy(matchTrigger = match.trigger)) },
                    label = { Text(match.label.ifBlank { match.trigger }) },
                )
            }
        }
    }
    OutlinedTextField(
        value = draft.matchTrigger,
        onValueChange = { onChange(draft.copy(matchTrigger = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_match_trigger)) },
        supportingText = { HelperText(stringResource(R.string.editor_match_trigger_help)) },
        singleLine = true,
    )
}

@Composable
internal fun CounterBody(
    draft: VariableDraft,
    variableName: String,
    onChange: (VariableDraft) -> Unit,
) {
    OutlinedTextField(
        value = draft.counterKey,
        onValueChange = { onChange(draft.copy(counterKey = it.trim())) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_counter_key)) },
        placeholder = { Text(variableName.ifBlank { "counter" }) },
        supportingText = { HelperText(stringResource(R.string.editor_counter_key_help)) },
        singleLine = true,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        LongField(
            label = stringResource(R.string.editor_counter_start),
            value = draft.counterStart,
            onValue = { onChange(draft.copy(counterStart = it)) },
            modifier = Modifier.weight(1f),
            allowNegative = true,
        )
        LongField(
            label = stringResource(R.string.editor_counter_step),
            value = draft.counterStep,
            onValue = { onChange(draft.copy(counterStep = it)) },
            modifier = Modifier.weight(1f),
            allowNegative = true,
            isError = draft.counterStep == 0L,
            supportingText = if (draft.counterStep == 0L) stringResource(R.string.editor_counter_step_zero) else null,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        LongField(
            label = stringResource(R.string.editor_counter_pad),
            value = draft.counterPad.toLong(),
            onValue = { onChange(draft.copy(counterPad = it.toInt().coerceIn(0, VariableDraft.MAX_COUNTER_PAD))) },
            modifier = Modifier.weight(1f),
            supportingText = stringResource(R.string.editor_counter_pad_help),
        )
        OutlinedTextField(
            value = draft.counterPrefix,
            onValueChange = { onChange(draft.copy(counterPrefix = it)) },
            modifier = Modifier.weight(1f),
            label = { Text(stringResource(R.string.editor_counter_prefix)) },
            singleLine = true,
        )
    }
}

@Composable
internal fun UuidBody(draft: VariableDraft, onChange: (VariableDraft) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(UuidFormat.entries) { format ->
            FilterChip(
                selected = draft.uuidFormat == format,
                onClick = { onChange(draft.copy(uuidFormat = format)) },
                label = {
                    Text(
                        stringResource(
                            when (format) {
                                UuidFormat.FULL -> R.string.editor_uuid_full
                                UuidFormat.SHORT -> R.string.editor_uuid_short
                                UuidFormat.COMPACT -> R.string.editor_uuid_compact
                                UuidFormat.UPPER -> R.string.editor_uuid_upper
                            },
                        ),
                    )
                },
            )
        }
    }
    HelperText(stringResource(R.string.editor_uuid_help))
}

@Composable
internal fun ContactBody(
    draft: VariableDraft,
    variableName: String,
    onChange: (VariableDraft) -> Unit,
) {
    OutlinedTextField(
        value = draft.contactField,
        onValueChange = { onChange(draft.copy(contactField = it.trim())) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_contact_field)) },
        placeholder = { Text(variableName.ifBlank { "email" }) },
        supportingText = { HelperText(stringResource(R.string.editor_contact_field_help)) },
        singleLine = true,
    )
    OutlinedTextField(
        value = draft.contactFallback,
        onValueChange = { onChange(draft.copy(contactFallback = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_fallback)) },
        supportingText = { HelperText(stringResource(R.string.editor_contact_fallback_help)) },
        singleLine = true,
    )
}

@Composable
internal fun PluginBody(
    draft: VariableDraft,
    variableName: String,
    onChange: (VariableDraft) -> Unit,
) {
    OutlinedTextField(
        value = draft.pluginId,
        onValueChange = { onChange(draft.copy(pluginId = it.trim())) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_plugin_id)) },
        supportingText = { HelperText(stringResource(R.string.editor_plugin_id_help)) },
        isError = draft.pluginId.isBlank(),
        singleLine = true,
    )
    OutlinedTextField(
        value = draft.pluginKey,
        onValueChange = { onChange(draft.copy(pluginKey = it.trim())) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_plugin_key)) },
        placeholder = { Text(variableName.ifBlank { "value" }) },
        singleLine = true,
    )
    OutlinedTextField(
        value = draft.pluginFallback,
        onValueChange = { onChange(draft.copy(pluginFallback = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_fallback)) },
        supportingText = { HelperText(stringResource(R.string.editor_plugin_fallback_help)) },
        singleLine = true,
    )
}

/** Editable list of single-line strings with add and remove buttons. */
@Composable
internal fun StringListEditor(
    items: List<String>,
    onItemsChanged: (List<String>) -> Unit,
    placeholder: String,
    addLabel: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { index, item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = item,
                    onValueChange = { next ->
                        onItemsChanged(items.toMutableList().also { it[index] = next })
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                )
                IconButton(onClick = { onItemsChanged(items.filterIndexed { i, _ -> i != index }) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.editor_remove_item))
                }
            }
        }
        OutlinedButton(onClick = { onItemsChanged(items + "") }) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(addLabel, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

@Composable
internal fun LengthField(value: Int, onValue: (Int) -> Unit) {
    LongField(
        label = stringResource(R.string.editor_random_length),
        value = value.toLong(),
        onValue = { onValue(it.toInt()) },
        modifier = Modifier.fillMaxWidth(),
        supportingText = stringResource(R.string.editor_random_length_help),
    )
}

/**
 * Whole-number field that keeps what the user typed while it is not a number yet
 * (for example a lone minus sign) and only reports valid values.
 */
@Composable
internal fun LongField(
    label: String,
    value: Long,
    onValue: (Long) -> Unit,
    modifier: Modifier = Modifier,
    allowNegative: Boolean = false,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            val cleaned = raw.filter { it.isDigit() || (allowNegative && it == '-' && raw.indexOf('-') == 0) }
            text = cleaned
            cleaned.toLongOrNull()?.let(onValue)
        },
        modifier = modifier,
        label = { Text(label) },
        supportingText = {
            if (supportingText != null) HelperText(supportingText)
        },
        isError = isError,
        singleLine = true,
    )
}
