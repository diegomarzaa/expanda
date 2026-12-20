package dev.diego.expanda.ui.notes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.R
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.NoteFormat
import dev.diego.expanda.service.ExpansionAccessibilityService
import dev.diego.expanda.ui.settings.AppLocale
import dev.diego.expanda.ui.theme.ExpandaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Small note box over the current app, for selected text, shared text and the quick settings button. */
class QuickNoteActivity : ComponentActivity() {
    private val app get() = application as ExpandaApplication

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val received = receivedText()
        setContent {
            val settings by app.settingsRepository.settings.collectAsState()
            val targets by app.pluginRegistry.captureTargets.collectAsState()
            val plugins by app.pluginRegistry.plugins.collectAsState()
            val enabled = plugins.any { it.descriptor.id == BuiltInPlugins.QUICK_CAPTURE && it.isActive }
            ExpandaTheme(settings) {
                if (enabled) {
                    NoteBox(received, targets, onDismiss = ::finish, onSave = ::save)
                } else {
                    AlertDialog(
                        onDismissRequest = ::finish,
                        title = { Text(stringResource(R.string.plg_quick_capture_name)) },
                        text = { Text(stringResource(R.string.qn_turned_off)) },
                        confirmButton = { TextButton(onClick = ::finish) { Text(stringResource(R.string.ui_close)) } },
                    )
                }
            }
        }
    }

    private fun receivedText(): String {
        val text = when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_SEND -> NoteFormat.fromShare(
                text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty(),
                title = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE),
            )
            else -> null
        }
        return text.orEmpty()
    }

    private fun save(text: String, target: CaptureTargetConfig) {
        // The app's scope, so closing this window does not cancel the save.
        val context = applicationContext
        val saved = getString(R.string.svc_saved_to, target.name)
        val failed = getString(R.string.svc_note_failed)
        app.applicationScope.launch {
            val result = withContext(Dispatchers.IO) { app.pluginRegistry.quickCapture.appendNote(text, target) }
            withContext(Dispatchers.Main) {
                val note = result.getOrNull()?.note
                if (note == null || !ExpansionAccessibilityService.showSavedNote(note)) {
                    Toast.makeText(context, if (note != null) saved else failed, Toast.LENGTH_LONG).show()
                }
            }
        }
        finish()
    }
}

@Composable
private fun NoteBox(
    received: String,
    targets: List<CaptureTargetConfig>,
    onDismiss: () -> Unit,
    onSave: (String, CaptureTargetConfig) -> Unit,
) {
    // Text from other apps can be too long for the saved state, and it is still in the intent.
    var text by remember { mutableStateOf(received) }
    var targetId by rememberSaveable { mutableStateOf<String?>(null) }
    val target = targets.firstOrNull { it.id == targetId } ?: targets.firstOrNull() ?: return
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (received.isEmpty()) focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plg_quick_capture_name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.svc_note_hint)) },
                    minLines = 3,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                if (targets.size > 1) DestinationChips(targets, target.id) { targetId = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text, target) }, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.ui_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
