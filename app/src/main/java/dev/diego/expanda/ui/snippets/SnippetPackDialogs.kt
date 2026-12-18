package dev.diego.expanda.ui.snippets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.packs.SnippetConflictChoice

/**
 * Asked only when a pack reuses triggers that belong to snippets outside the packs being added.
 * Lists a few of them so the user can recognise the conflict.
 */
@Composable
internal fun SnippetConflictDialog(
    conflictingTriggers: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (SnippetConflictChoice) -> Unit,
) {
    var choice by remember { mutableStateOf(SnippetConflictChoice.ADD_NEW_ONLY) }
    val options = listOf(
        SnippetConflictChoice.ADD_NEW_ONLY to R.string.snp_conflict_keep_new,
        SnippetConflictChoice.REPLACE_EXISTING to R.string.snp_conflict_replace,
        SnippetConflictChoice.KEEP_BOTH to R.string.snp_conflict_keep_both,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.snp_conflict_title)) },
        text = {
            Column {
                Text(
                    stringResource(
                        R.string.snp_conflict_text,
                        conflictingTriggers.size,
                        conflictingTriggers.take(3).joinToString(", "),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                options.forEach { (option, labelRes) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .selectable(
                                selected = choice == option,
                                onClick = { choice = option },
                                role = Role.RadioButton,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = choice == option, onClick = null)
                        Text(stringResource(labelRes), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(choice) }) { Text(stringResource(R.string.snp_conflict_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.snp_cancel)) }
        },
    )
}
