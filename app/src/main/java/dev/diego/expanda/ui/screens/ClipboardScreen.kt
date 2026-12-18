package dev.diego.expanda.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.R
import dev.diego.expanda.data.ClipboardEntry

/** Search only appears once the history is long enough to need it. */
private const val SEARCH_THRESHOLD = 8

/**
 * Clipboard history as the body of the "Historial del portapapeles" plugin screen (no own title or toggle).
 * Pinned entries come first. Tapping an entry copies it; the row menu pins, creates a snippet or deletes.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun ClipboardScreen(
    entries: List<ClipboardEntry>,
    enabled: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onClearUnpinned: () -> Unit,
    onCreateSnippetFromText: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val showSearch = entries.size > SEARCH_THRESHOLD
    val needle = if (showSearch) query.trim() else ""
    val shown = remember(entries, needle) {
        entries
            .filter { needle.isEmpty() || it.text.contains(needle, ignoreCase = true) }
            .sortedByDescending { it.pinned } // stable: pinned first, recency kept within each group
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showSearch) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.clipboard_search_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.act_clip_more_cd))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.clipboard_clear_unpinned)) },
                        enabled = entries.any { !it.pinned },
                        onClick = {
                            menuOpen = false
                            confirmClear = true
                        },
                    )
                }
            }
        }

        if (shown.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                EmptyClipboardState(enabled = enabled, searching = needle.isNotEmpty())
            }
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(shown, key = { it.id }) { entry ->
                    ClipboardEntryRow(
                        entry = entry,
                        onCopy = { copyClipboardText(context, entry.text) },
                        onTogglePin = { onTogglePin(entry.id, !entry.pinned) },
                        onCreateSnippet = { onCreateSnippetFromText(entry.text) },
                        onDelete = { onDelete(entry.id) },
                    )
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
private fun EmptyClipboardState(enabled: Boolean, searching: Boolean) {
    val message = when {
        searching -> stringResource(R.string.clipboard_no_search_matches)
        !enabled -> stringResource(R.string.act_clip_off)
        else -> stringResource(R.string.act_clip_empty)
    }
    Row(
        Modifier.padding(horizontal = 32.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.ContentPaste,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            message,
            modifier = Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ClipboardEntryRow(
    entry: ClipboardEntry,
    onCopy: () -> Unit,
    onTogglePin: () -> Unit,
    onCreateSnippet: () -> Unit,
    onDelete: () -> Unit,
) {
    val relativeTime = remember(entry.createdAt) {
        DateUtils.getRelativeTimeSpanString(
            entry.createdAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }
    var menuOpen by remember { mutableStateOf(false) }
    val copyLabel = stringResource(R.string.act_clip_copy)
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClickLabel = copyLabel, onClick = onCopy),
        leadingContent = if (entry.pinned) ({
            Icon(
                Icons.Default.PushPin,
                contentDescription = stringResource(R.string.act_clip_pinned_cd),
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }) else null,
        headlineContent = {
            Text(entry.text.trim(), maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                relativeTime,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.act_clip_more_cd))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (entry.pinned) R.string.act_clip_unpin else R.string.act_clip_pin)) },
                        onClick = {
                            menuOpen = false
                            onTogglePin()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.act_clip_create_snippet)) },
                        onClick = {
                            menuOpen = false
                            onCreateSnippet()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.act_clip_delete)) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        },
    )
}

private fun copyClipboardText(context: Context, text: String) {
    val app = context.applicationContext as? ExpandaApplication
    app?.clipboardMonitor?.markSelfWrite(text)
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Expanda clipboard", text))
    Toast.makeText(context, R.string.clipboard_copied_toast, Toast.LENGTH_SHORT).show()
}
