package dev.diego.expanda.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.R
import dev.diego.expanda.data.ClipboardEntry
import java.text.DateFormat
import java.util.Date

@Composable
fun ClipboardScreen(
    entries: List<ClipboardEntry>,
    enabled: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onClearUnpinned: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    val filtered = remember(entries, query) {
        val q = query.trim()
        if (q.isEmpty()) entries else entries.filter { it.text.contains(q, ignoreCase = true) }
    }
    val pinned = filtered.filter { it.pinned }
    val recent = filtered.filterNot { it.pinned }

    Column(Modifier.fillMaxSize()) {
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ContentPaste, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            stringResource(R.string.clipboard_history_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            stringResource(R.string.clipboard_history_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enabled, onCheckedChange = onToggleEnabled)
                }
                if (entries.any { !it.pinned }) {
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Icon(Icons.Default.DeleteSweep, null)
                        Text("  " + stringResource(R.string.clipboard_clear_unpinned))
                    }
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            placeholder = { Text(stringResource(R.string.clipboard_search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isNotEmpty()) ({
                IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, null) }
            }) else null,
            singleLine = true,
        )

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.ContentPaste,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (!enabled) stringResource(R.string.clipboard_disabled_empty)
                        else if (query.isNotBlank()) stringResource(R.string.clipboard_no_search_matches)
                        else stringResource(R.string.clipboard_empty_state),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (pinned.isNotEmpty()) {
                    item(key = "header_pinned") {
                        Text(
                            stringResource(R.string.clipboard_pinned_header),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    items(pinned, key = { "pin_${it.id}" }) { entry ->
                        ClipboardEntryRow(
                            entry = entry,
                            onCopy = {
                                copyClipboardText(context, entry.text)
                            },
                            onTogglePin = { onTogglePin(entry.id, false) },
                            onDelete = { onDelete(entry.id) },
                        )
                        HorizontalDivider()
                    }
                }
                if (recent.isNotEmpty()) {
                    item(key = "header_recent") {
                        Text(
                            stringResource(R.string.clipboard_recent_header),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(recent, key = { "rec_${it.id}" }) { entry ->
                        ClipboardEntryRow(
                            entry = entry,
                            onCopy = { copyClipboardText(context, entry.text) },
                            onTogglePin = { onTogglePin(entry.id, true) },
                            onDelete = { onDelete(entry.id) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.clipboard_clear_unpinned_confirm_title)) },
            text = { Text(stringResource(R.string.clipboard_clear_unpinned_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onClearUnpinned()
                    confirmClear = false
                }) { Text(stringResource(R.string.action_clear)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun ClipboardEntryRow(
    entry: ClipboardEntry,
    onCopy: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
) {
    val timestamp = remember(entry.createdAt) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.createdAt))
    }
    ListItem(
        headlineContent = {
            Text(
                entry.text.trim(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = { Text("${entry.text.length} chars · $timestamp") },
        trailingContent = {
            Row {
                IconButton(onClick = onTogglePin) {
                    Icon(
                        Icons.Default.PushPin,
                        contentDescription = if (entry.pinned) "Unpin" else "Pin",
                        tint = if (entry.pinned) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onCopy) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete")
                }
            }
        },
    )
}

private fun copyClipboardText(context: android.content.Context, text: String) {
    val app = context.applicationContext as? ExpandaApplication
    app?.clipboardMonitor?.markSelfWrite(text)
    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Expanda clipboard", text))
    Toast.makeText(context, R.string.clipboard_copied_toast, Toast.LENGTH_SHORT).show()
}
