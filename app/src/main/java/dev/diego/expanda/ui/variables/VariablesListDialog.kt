package dev.diego.expanda.ui.variables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.TemplateVariable

/** Lists the variables of this snippet and the global ones, with insert and edit actions. */
@Composable
internal fun VariablesListDialog(
    localVariables: List<TemplateVariable>,
    globalVariables: List<TemplateVariable>,
    onDismiss: () -> Unit,
    onInsert: (TemplateVariable) -> Unit,
    onEdit: (TemplateVariable, Boolean) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_variables_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (localVariables.isEmpty() && globalVariables.isEmpty()) {
                    HelperText(stringResource(R.string.editor_variables_empty))
                }
                if (localVariables.isNotEmpty()) {
                    Text(
                        stringResource(R.string.editor_variables_this_snippet),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    localVariables.forEach { variable ->
                        VariableRow(
                            variable = variable,
                            onInsert = { onInsert(variable) },
                            onEdit = { onEdit(variable, false) },
                        )
                    }
                }
                if (localVariables.isNotEmpty() && globalVariables.isNotEmpty()) {
                    HorizontalDivider()
                }
                if (globalVariables.isNotEmpty()) {
                    Text(
                        stringResource(R.string.editor_variables_everywhere),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    globalVariables.forEach { variable ->
                        VariableRow(
                            variable = variable,
                            onInsert = { onInsert(variable) },
                            onEdit = { onEdit(variable, true) },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.editor_close))
            }
        },
    )
}

@Composable
private fun VariableRow(
    variable: TemplateVariable,
    onInsert: () -> Unit,
    onEdit: () -> Unit,
) {
    val label = variableTypeLabel(variable.type)
    ListItem(
        headlineContent = { Text("{{${variable.name}}}") },
        supportingContent = { HelperText(label) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onInsert) {
                    Text(stringResource(R.string.editor_insert_here))
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = stringResource(R.string.editor_edit_named, variable.name),
                    )
                }
            }
        },
    )
}
