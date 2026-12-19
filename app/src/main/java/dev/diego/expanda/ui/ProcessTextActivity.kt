package dev.diego.expanda.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.R
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import dev.diego.expanda.engine.ActionDefinition
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.ui.settings.AppLocale
import dev.diego.expanda.ui.theme.ExpandaTheme

class ProcessTextActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    private val selectedText: String by lazy {
        intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (selectedText.isEmpty()) {
            finish()
            return
        }
        val isReadOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        setContent {
            val settings by (application as ExpandaApplication).settingsRepository.settings.collectAsState()
            ExpandaTheme(settings) {
                val user by (application as ExpandaApplication).actionSettingsStore.userActions.collectAsState()
                val options by (application as ExpandaApplication).actionSettingsStore.options.collectAsState()
                ActionChooser(
                    text = selectedText,
                    user = user,
                    options = options,
                    readOnly = isReadOnly,
                    select = { value ->
                        if (isReadOnly) {
                            val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            (application as ExpandaApplication).clipboardMonitor.markSelfWrite(value)
                            cb.setPrimaryClip(android.content.ClipData.newPlainText("Expanda text", value))
                            android.widget.Toast.makeText(this, getString(R.string.act_process_copied), android.widget.Toast.LENGTH_SHORT).show()
                            finish()
                        } else {
                            returnText(value)
                        }
                    },
                ) { finish() }
            }
        }
    }

    private fun returnText(value: String) {
        if (intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)) {
            finish()
            return
        }
        setResult(Activity.RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, value))
        finish()
    }
}

@Composable
private fun ActionChooser(
    text: String,
    user: dev.diego.expanda.engine.UserActions,
    options: Map<String, String>,
    readOnly: Boolean,
    select: (String) -> Unit,
    dismiss: () -> Unit,
) {
    val engine = remember { ActionEngine() }
    val runner = (androidx.compose.ui.platform.LocalContext.current.applicationContext as ExpandaApplication).scriptRunner
    // The user's own actions first: they are what they reach for most.
    val actions = ActionEngine.userDefinitions(user).toList() +
        ActionEngine.definitions.filter(ActionDefinition::supportsSelectedText)
    // Scripts run asynchronously: their rows show a spinner until the result is ready.
    val results = actions.map { action -> androidx.compose.runtime.key(action.id) {
        val plan = ActionEngine.planFor(action.id, user, options)?.takeIf { it.isAsync }
        val result by if (plan != null && plan.isAsync) {
            produceState<ChooserResult>(ChooserResult.Loading, plan, text) {
                value = (plan.run(text, runner, java.util.Locale.getDefault().toLanguageTag()) as? dev.diego.expanda.engine.TransformResult.Done)
                    ?.text?.let { ChooserResult.Ready(it) } ?: ChooserResult.None
            }
        } else {
            remember(action.id, text, user, options) {
                mutableStateOf(
                    engine.processSelectedText(action.id, text, user, options)?.let { ChooserResult.Ready(it) } ?: ChooserResult.None,
                )
            }
        }
        action to result
    } }.filter { (_, result) -> result == ChooserResult.Loading || (result as? ChooserResult.Ready)?.text?.let { it != text } == true }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.act_process_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (results.isEmpty()) Text(stringResource(R.string.act_process_no_change))
                results.forEach { (action, result) ->
                    ListItem(
                        headlineContent = { Text(action.label ?: stringResource(action.titleRes)) },
                        supportingContent = { Text(stringResource(action.descriptionRes)) },
                        modifier = Modifier.fillMaxWidth(),
                        trailingContent = {
                            if (result is ChooserResult.Ready) {
                                TextButton(onClick = { select(result.text) }) {
                                    Text(stringResource(if (readOnly) R.string.act_copy else R.string.act_use))
                                }
                            } else {
                                androidx.compose.material3.CircularProgressIndicator(
                                    Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private sealed interface ChooserResult {
    data object Loading : ChooserResult
    data object None : ChooserResult
    data class Ready(val text: String) : ChooserResult
}
