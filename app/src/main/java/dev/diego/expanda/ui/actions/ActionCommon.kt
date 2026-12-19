package dev.diego.expanda.ui.actions

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.ActionCategory
import dev.diego.expanda.engine.ActionDefinition

/** The shortcut the user actually types: their override when set, otherwise the built-in default. */
internal fun ActionDefinition.effectiveShortcut(overrides: Map<String, String>): String =
    overrides[id]?.takeIf(String::isNotBlank) ?: shortcut

internal fun ActionCategory.nameRes(): Int = when (this) {
    ActionCategory.CUSTOM -> R.string.act_custom_section
    ActionCategory.NUMBER -> R.string.act_cat_number
    ActionCategory.TEXT -> R.string.act_cat_text
    ActionCategory.SELECTION -> R.string.act_cat_selection
    ActionCategory.DELETION -> R.string.act_cat_deletion
    ActionCategory.CURSOR -> R.string.act_cat_cursor
    ActionCategory.CLIPBOARD -> R.string.act_cat_clipboard
    ActionCategory.ANDROID -> R.string.act_cat_android
    ActionCategory.EXPANDA -> R.string.act_cat_expanda
}

@Composable
internal fun ShortcutChip(shortcut: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            shortcut,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
        )
    }
}

private val exampleEngine = dev.diego.expanda.engine.ActionEngine()

/** What running an action's own example produces, so the catalog never shows a made-up result. */
internal sealed interface ActionExampleResult {
    /** The text changes: [before] is what the user types (caret as "|"), [after] the result. */
    data class Changes(val before: String, val after: String, val copied: String? = null) : ActionExampleResult
    /** The text stays as it is and [copied] goes to the clipboard. */
    data class Copies(val copied: String) : ActionExampleResult
    /** The action opens or toggles something; its description says what. */
    data object Opens : ActionExampleResult
}

internal fun ActionDefinition.runExample(options: Map<String, String> = emptyMap()): ActionExampleResult {
    val context = dev.diego.expanda.engine.ActionEngine.exampleContext(this).copy(options = options)
    val outcome = exampleEngine.execute(context, enabledActionIds = setOf(id))
        ?: return ActionExampleResult.Opens
    val before = example.input.removeSuffix("|")
    val typedText = example.input.replace("|", "")
    return when (val request = outcome.request) {
        null -> ActionExampleResult.Changes(before, dev.diego.expanda.engine.ActionEngine.preview(outcome))
        is dev.diego.expanda.engine.ActionRequest.Copy ->
            if (outcome.text == typedText) ActionExampleResult.Copies(request.text)
            else ActionExampleResult.Changes(before, outcome.text, copied = request.text)
        else -> ActionExampleResult.Opens
    }
}

/** One line for the catalog row. */
@Composable
internal fun ActionDefinition.exampleLine(options: Map<String, String> = emptyMap()): String {
    fun flat(value: String) = value.replace("\n", " / ")
    return when (val result = androidx.compose.runtime.remember(id, options) { runExample(options) }) {
        is ActionExampleResult.Changes -> {
            val after = flat(result.after).ifEmpty { androidx.compose.ui.res.stringResource(R.string.act_example_empty) }
            val line = androidx.compose.ui.res.stringResource(R.string.act_example_format, flat(result.before), after)
            result.copied?.let { androidx.compose.ui.res.stringResource(R.string.act_example_and_copies, line, flat(it)) } ?: line
        }
        is ActionExampleResult.Copies -> androidx.compose.ui.res.stringResource(R.string.act_example_copies, flat(result.copied))
        ActionExampleResult.Opens -> androidx.compose.ui.res.stringResource(descriptionRes)
    }
}
