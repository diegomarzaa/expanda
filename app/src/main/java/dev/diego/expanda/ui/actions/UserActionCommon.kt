package dev.diego.expanda.ui.actions

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.R
import dev.diego.expanda.engine.ActionChain
import dev.diego.expanda.engine.ActionEngine
import dev.diego.expanda.engine.ActionScope
import dev.diego.expanda.engine.ScriptException
import dev.diego.expanda.engine.UserActions
import dev.diego.expanda.engine.script.SandboxScriptRunner
import java.io.File

/** "Applies to: whole field / current line / before the cursor". */
@Composable
internal fun ScopeChips(scope: ActionScope, onChange: (ActionScope) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.act_scope_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActionScope.entries.forEach { option ->
                FilterChip(
                    selected = scope == option,
                    onClick = { onChange(option) },
                    label = { Text(stringResource(option.labelRes)) },
                )
            }
        }
    }
}

internal val ActionScope.labelRes: Int
    get() = when (this) {
        ActionScope.FIELD -> R.string.act_scope_field
        ActionScope.LINE -> R.string.act_scope_line
        ActionScope.BEFORE_CURSOR -> R.string.act_scope_before
    }

/** Why [shortcut] cannot be used, or null when it can. */
@Composable
internal fun shortcutError(shortcut: String, otherShortcuts: Collection<String>): String? {
    val normalized = shortcut.trim()
    return when {
        normalized.isEmpty() -> stringResource(R.string.act_shortcut_error_empty)
        normalized.any(Char::isWhitespace) -> stringResource(R.string.act_shortcut_error_spaces)
        normalized in otherShortcuts -> stringResource(R.string.act_shortcut_error_duplicate)
        else -> null
    }
}

@Composable
internal fun ShortcutField(value: String, onChange: (String) -> Unit, error: String?) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.act_shortcut_label)) },
        supportingText = { Text(error ?: stringResource(R.string.act_user_shortcut_hint)) },
        isError = error != null,
        singleLine = true,
    )
}

/** Title of an editor sheet, with a share button for saved actions. */
@Composable
internal fun EditorTitle(title: String, onShare: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (onShare != null) {
            IconButton(onClick = onShare) { Icon(Icons.Default.Share, stringResource(R.string.act_share)) }
        }
    }
}

/** Cancel (new) or Delete (saved) on the left, Save on the right. */
@Composable
internal fun EditorButtons(isNew: Boolean, canSave: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (isNew) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        } else {
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.act_custom_delete), color = MaterialTheme.colorScheme.error)
            }
        }
        Button(onClick = onSave, enabled = canSave) { Text(stringResource(R.string.act_save)) }
    }
}

/** Name of chain step [id]: a user action's name, a built-in title, or "deleted". */
@Composable
internal fun stepLabel(id: String, user: UserActions): String {
    user.replacement(id)?.let { return it.displayName }
    user.script(id)?.let { return it.displayName }
    ActionChain.parseInlineRule(id)?.let { rule ->
        return if (rule.regex) stringResource(R.string.act_custom_regex_summary, rule.find, rule.replace) else rule.summary
    }
    val definition = ActionEngine.definitions.firstOrNull { it.id == id }
        ?: return stringResource(R.string.act_step_missing)
    return stringResource(definition.titleRes)
}

@Composable
internal fun scriptErrorText(error: ScriptException?): String = when (error?.kind) {
    ScriptException.Kind.TIMEOUT -> stringResource(R.string.act_script_timeout)
    ScriptException.Kind.UNAVAILABLE -> stringResource(R.string.act_script_unavailable)
    else -> error?.line?.let { stringResource(R.string.act_script_error_line, it, error.message.orEmpty()) }
        ?: error?.message.orEmpty()
}

@Composable
internal fun rememberScriptRunner(): SandboxScriptRunner =
    (LocalContext.current.applicationContext as ExpandaApplication).scriptRunner

/** Writes [json] to a cache file and opens the share sheet with it. */
internal fun shareActionsFile(context: Context, json: String, name: String) {
    val dir = File(context.cacheDir, "shared-actions").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val safe = name.trim().replace(Regex("[^\\p{L}\\p{N}._-]+"), "-").trim('-').ifEmpty { "actions" }.take(40)
    val file = File(dir, safe + UserActions.FILE_EXTENSION).apply { writeText(json) }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".pluginimages", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/json")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(
        Intent.createChooser(send, context.getString(R.string.act_share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
