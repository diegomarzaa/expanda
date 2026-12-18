package dev.diego.expanda.ui.variables

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DynamicForm
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.EditableVariableType

internal fun EditableVariableType.icon(): ImageVector = when (this) {
    EditableVariableType.TEXT -> Icons.Default.TextFields
    EditableVariableType.DATE -> Icons.Default.DateRange
    EditableVariableType.CLIPBOARD -> Icons.Default.ContentPaste
    EditableVariableType.RANDOM -> Icons.Default.Casino
    EditableVariableType.CHOICE -> Icons.Default.Checklist
    EditableVariableType.FORM -> Icons.Default.DynamicForm
    EditableVariableType.MATCH -> Icons.AutoMirrored.Filled.CallMerge
    EditableVariableType.COUNTER -> Icons.Default.Numbers
    EditableVariableType.UUID -> Icons.Default.Fingerprint
    EditableVariableType.CONTACT -> Icons.Default.Contacts
    EditableVariableType.PLUGIN -> Icons.Default.Extension
}

@Composable
internal fun EditableVariableType.label(): String = stringResource(
    when (this) {
        EditableVariableType.TEXT -> R.string.editor_type_text
        EditableVariableType.DATE -> R.string.editor_type_date
        EditableVariableType.CLIPBOARD -> R.string.editor_type_clipboard
        EditableVariableType.RANDOM -> R.string.editor_type_random
        EditableVariableType.CHOICE -> R.string.editor_type_choice
        EditableVariableType.FORM -> R.string.editor_type_form
        EditableVariableType.MATCH -> R.string.editor_type_match
        EditableVariableType.COUNTER -> R.string.editor_type_counter
        EditableVariableType.UUID -> R.string.editor_type_uuid
        EditableVariableType.CONTACT -> R.string.editor_type_contact
        EditableVariableType.PLUGIN -> R.string.editor_type_plugin
    },
)

/** Label for a stored type string, including types this editor preserves but does not edit. */
@Composable
internal fun variableTypeLabel(type: String): String =
    EditableVariableType.fromType(type)?.label()
        ?: stringResource(R.string.editor_type_preserved)

@Composable
internal fun HelperText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
    )
}

/** Shows what the variable will produce, rendered with the real renderer. */
@Composable
internal fun ExamplePreview(
    value: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.editor_preview_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                value.ifEmpty { stringResource(R.string.editor_preview_empty) },
                style = MaterialTheme.typography.bodyLarge,
                color = if (value.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun VerticalGap(height: Int = 8) {
    Spacer(Modifier.height(height.dp))
}

@Composable
internal fun TypeBadge(type: EditableVariableType) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            type.icon(),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.size(8.dp))
        Text(type.label(), style = MaterialTheme.typography.labelLarge)
    }
}
