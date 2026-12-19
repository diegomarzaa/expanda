package dev.diego.expanda.ui.actions

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.engine.CustomReplacement

/** The part of a replacement the user edits: what to find, what to put, and how to match. */
data class ReplacementDraft(
    val find: String,
    val replace: String,
    val regex: Boolean,
    val ignoreCase: Boolean,
) {
    fun applyTo(rule: CustomReplacement) = rule.copy(find = find, replace = replace, regex = regex, ignoreCase = ignoreCase)

    companion object {
        fun of(rule: CustomReplacement) = ReplacementDraft(rule.find, rule.replace, rule.regex, rule.ignoreCase)
    }
}

/** Ready-made regex rules to start from; they double as examples of what a rule can do. */
internal enum class ReplacementPreset(
    @param:StringRes val nameRes: Int,
    val find: String,
    val replace: String,
    /** A text that shows the rule at work, put in the test field when the preset is picked. */
    val sample: String,
) {
    COLLAPSE_SPACES(R.string.act_preset_collapse_spaces, " {2,}", " ", "one   two    three  four"),
    TRAILING_SPACES(R.string.act_preset_trailing_spaces, "(?m)[ \\t]+$", "", "first line   \nsecond line\t\t\nthird"),
    ISO_TO_DMY(R.string.act_preset_iso_to_dmy, "(\\d{4})-(\\d{2})-(\\d{2})", "$3/$2/$1", "Due 2026-12-18, paid 2027-01-05"),
    SWAP_NAMES(R.string.act_preset_swap_names, "(\\w+),\\s*(\\w+)", "$2 $1", "Lovelace, Ada\nTuring, Alan"),
    SNAKE_TO_KEBAB(R.string.act_preset_snake_kebab, "(?<=\\w)_(?=\\w)", "-", "user_profile_page and _private"),
    LINES_TO_LIST(R.string.act_preset_lines_list, "(?m)^(.+)$", "- $1", "milk\neggs\nbread"),
    LINES_TO_TASKS(R.string.act_preset_lines_tasks, "(?m)^(.+)$", "- [ ] $1", "call the bank\nbook flights\nwater plants"),
    REMOVE_BOLD(R.string.act_preset_remove_bold, "\\*\\*(.+?)\\*\\*", "$1", "This is **bold** and **this too**"),
    URLS_TO_LINKS(R.string.act_preset_url_links, "(https?://\\S+)", "[$1]($1)", "Docs at https://example.com/docs today"),
    HIDE_PHONES(R.string.act_preset_hide_phones, "\\d{7}(\\d{2})", "*******$1", "Call me at 612345678"),
    HIDE_EMAILS(R.string.act_preset_hide_emails, "[\\w.+-]+@[\\w-]+\\.[\\w.]+", "[email]", "Write to ada@example.com or alan.t@mail.org"),
    REMOVE_COMMENTS(R.string.act_preset_remove_comments, "(?m)[ \\t]*//.*$", "", "val total = 3 // items\nval tax = 0.21 // VAT"),
    ;

    val draft get() = ReplacementDraft(find, replace, regex = true, ignoreCase = false)
}

/** "Start from an example": one chip per example, scrolling sideways. */
@Composable
internal fun ExampleChipRow(names: List<String>, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.act_custom_presets),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            names.forEachIndexed { index, name -> AssistChip(onClick = { onPick(index) }, label = { Text(name) }) }
        }
    }
}

/** One row of preset chips; picking one fills the fields (and the name, through [onPick]). */
@Composable
internal fun ReplacementPresetRow(onPick: (ReplacementPreset) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.act_custom_presets),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReplacementPreset.entries.forEach { preset ->
                AssistChip(onClick = { onPick(preset) }, label = { Text(stringResource(preset.nameRes)) })
            }
        }
    }
}

/**
 * Find / replace fields, the regex and case switches, and a live preview on a sample the user
 * types. Shared by the user's replacements and the built-in replacement actions.
 */
@Composable
internal fun ReplacementFields(
    draft: ReplacementDraft,
    onChange: (ReplacementDraft) -> Unit,
    sample: String,
    onSampleChange: (String) -> Unit,
) {
    val rule = draft.applyTo(CustomReplacement())
    val patternError = if (draft.find.isEmpty()) null else rule.validationError()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = draft.find,
            onValueChange = { onChange(draft.copy(find = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.act_custom_find)) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            isError = patternError != null,
            supportingText = patternError?.let { { Text(stringResource(R.string.act_custom_regex_error, it)) } },
        )
        OutlinedTextField(
            value = draft.replace,
            onValueChange = { onChange(draft.copy(replace = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.act_custom_replace)) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            supportingText = if (draft.regex) {
                { Text(stringResource(R.string.act_custom_groups_hint)) }
            } else {
                null
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.regex,
                onClick = { onChange(draft.copy(regex = !draft.regex)) },
                label = { Text(stringResource(R.string.act_custom_regex)) },
            )
            FilterChip(
                selected = draft.ignoreCase,
                onClick = { onChange(draft.copy(ignoreCase = !draft.ignoreCase)) },
                label = { Text(stringResource(R.string.act_custom_ignore_case)) },
            )
        }
        OutlinedTextField(
            value = sample,
            onValueChange = onSampleChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.act_custom_try)) },
            minLines = 2,
        )
        if (sample.isNotEmpty() && draft.find.isNotEmpty() && patternError == null) {
            val result = rule.apply(sample)
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        result == null -> stringResource(R.string.act_custom_too_slow)
                        result == sample -> stringResource(R.string.act_custom_no_match)
                        else -> result
                    },
                    modifier = Modifier.padding(12.dp),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** True when [draft] can be saved: something to find and a pattern that compiles. */
internal fun ReplacementDraft.isValid(): Boolean = find.isNotEmpty() && applyTo(CustomReplacement()).validationError() == null
