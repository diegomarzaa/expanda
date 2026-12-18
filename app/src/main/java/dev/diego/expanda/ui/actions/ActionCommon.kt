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
