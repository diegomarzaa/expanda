package dev.diego.expanda.ui.variables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.formFieldNames
import dev.diego.expanda.data.removeFormFieldPlaceholder
import dev.diego.expanda.engine.ChoiceOption
import dev.diego.expanda.engine.FormFieldConfig
import dev.diego.expanda.engine.FormFieldKind
import dev.diego.expanda.engine.VariableDraft
import dev.diego.expanda.engine.normalizeFormFieldName

@Composable
internal fun ChoiceBody(draft: VariableDraft, onChange: (VariableDraft) -> Unit) {
    HelperText(stringResource(R.string.editor_choice_help))
    fun replaceAt(index: Int, option: ChoiceOption?) {
        val next = draft.choiceOptions.toMutableList()
        if (option == null) next.removeAt(index) else next[index] = option
        onChange(draft.copy(choiceOptions = next))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        draft.choiceOptions.forEachIndexed { index, option ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = option.label,
                        onValueChange = { replaceAt(index, option.copy(label = it)) },
                        modifier = Modifier.weight(1f),
                        label = { Text(stringResource(R.string.editor_choice_label)) },
                        isError = option.label.isBlank(),
                        singleLine = true,
                    )
                    IconButton(onClick = { replaceAt(index, null) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.editor_remove_item))
                    }
                }
                OutlinedTextField(
                    value = option.value.orEmpty(),
                    onValueChange = { replaceAt(index, option.copy(value = it.takeIf(String::isNotEmpty))) },
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                    label = { Text(stringResource(R.string.editor_choice_value)) },
                    placeholder = { Text(option.label) },
                    singleLine = true,
                )
            }
        }
        OutlinedButton(onClick = { onChange(draft.copy(choiceOptions = draft.choiceOptions + ChoiceOption(""))) }) {
            Text(stringResource(R.string.editor_add_option))
        }
    }
}

@Composable
internal fun FormBody(draft: VariableDraft, onChange: (VariableDraft) -> Unit) {
    var newField by remember { mutableStateOf("") }
    val normalizedNew = normalizeFormFieldName(newField)

    OutlinedTextField(
        value = draft.formLayout,
        onValueChange = { onChange(draft.copy(formLayout = it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.editor_form_layout)) },
        supportingText = { HelperText(stringResource(R.string.editor_form_layout_help)) },
        minLines = 3,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = newField,
            onValueChange = { newField = it },
            modifier = Modifier.weight(1f),
            label = { Text(stringResource(R.string.editor_form_new_field)) },
            placeholder = { Text(stringResource(R.string.editor_form_new_field_example)) },
            singleLine = true,
        )
        OutlinedButton(
            enabled = normalizedNew.isNotBlank(),
            onClick = {
                val base = draft.formLayout.trimEnd()
                val layout = when {
                    "[[$normalizedNew]]" in base -> base
                    base.isBlank() -> "[[$normalizedNew]]"
                    else -> "$base [[$normalizedNew]]"
                }
                onChange(
                    draft.copy(
                        formLayout = layout,
                        formFields = draft.formFields + (normalizedNew to (draft.formFields[normalizedNew] ?: FormFieldConfig())),
                    ),
                )
                newField = ""
            },
        ) {
            Text(stringResource(R.string.editor_add))
        }
    }

    val fieldNames = formFieldNames(draft.formLayout)
    if (fieldNames.isNotEmpty()) {
        SectionTitle(stringResource(R.string.editor_form_fields))
    }
    fieldNames.forEach { field ->
        val config = draft.formFields[field] ?: FormFieldConfig()
        fun update(next: FormFieldConfig) {
            onChange(draft.copy(formFields = draft.formFields + (field to next)))
        }
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(field, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        HelperText(
                            if (config.defaultValue.isBlank()) "[[$field]]" else "[[$field=${config.defaultValue}]]",
                        )
                    }
                    TextButton(
                        onClick = {
                            onChange(
                                draft.copy(
                                    formLayout = removeFormFieldPlaceholder(draft.formLayout, field),
                                    formFields = draft.formFields - field,
                                ),
                            )
                        },
                    ) {
                        Text(stringResource(R.string.editor_remove_field), color = MaterialTheme.colorScheme.error)
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FormFieldKind.entries) { kind ->
                        FilterChip(
                            selected = config.kind == kind,
                            onClick = { update(config.copy(kind = kind)) },
                            label = { Text(formKindLabel(kind)) },
                        )
                    }
                }

                if (config.kind == FormFieldKind.CHOICE) {
                    StringListEditor(
                        items = config.options,
                        onItemsChanged = { options ->
                            update(
                                config.copy(
                                    options = options,
                                    defaultValue = config.defaultValue.takeIf { it in options }.orEmpty(),
                                ),
                            )
                        },
                        placeholder = stringResource(R.string.editor_option_placeholder),
                        addLabel = stringResource(R.string.editor_add_option),
                    )
                    if (config.options.any(String::isNotBlank)) {
                        SectionTitle(stringResource(R.string.editor_form_default_choice))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(config.options.filter(String::isNotBlank)) { option ->
                                FilterChip(
                                    selected = config.defaultValue == option,
                                    onClick = { update(config.copy(defaultValue = option)) },
                                    label = { Text(option) },
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = config.defaultValue,
                        onValueChange = { update(config.copy(defaultValue = it)) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.editor_form_default)) },
                        singleLine = config.kind != FormFieldKind.MULTILINE,
                        minLines = if (config.kind == FormFieldKind.MULTILINE) 3 else 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun formKindLabel(kind: FormFieldKind): String = stringResource(
    when (kind) {
        FormFieldKind.TEXT -> R.string.editor_form_kind_text
        FormFieldKind.MULTILINE -> R.string.editor_form_kind_multiline
        FormFieldKind.CHOICE -> R.string.editor_form_kind_choice
        FormFieldKind.DATE -> R.string.editor_form_kind_date
        FormFieldKind.TIME -> R.string.editor_form_kind_time
    },
)
