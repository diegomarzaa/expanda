package dev.diego.expanda.ui.variables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.isEspansoWord
import dev.diego.expanda.engine.ChoiceOption
import dev.diego.expanda.engine.DateFormatMapper
import dev.diego.expanda.engine.DatePreset
import dev.diego.expanda.engine.DateSpec
import dev.diego.expanda.engine.EditableVariableType
import dev.diego.expanda.engine.TemplatePreview
import dev.diego.expanda.engine.UuidFormat
import dev.diego.expanda.engine.VariableDraft
import dev.diego.expanda.engine.counterPreview
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

private const val LETTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
private const val DIGITS = "0123456789"

/** The strftime format for the user's locale, in the short day/month/year order of that locale. */
internal fun localDateFormat(): String =
    DateFormatMapper.presetsForLocale().firstOrNull { it.id == "local_short" }?.strftimeFormat ?: "%Y-%m-%d"

/**
 * Values used when an insert chip is pressed for a long time. Null for types that need input
 * from the user (a form, a list of snippets, a transform), which open the sheet instead.
 */
internal fun quickDefaultDraft(kind: EditableVariableType, yes: String, no: String): VariableDraft? = when (kind) {
    EditableVariableType.DATE -> VariableDraft(kind, dateFormat = localDateFormat())
    EditableVariableType.COUNTER -> VariableDraft(kind)
    EditableVariableType.RANDOM -> VariableDraft(kind, randomLength = 6, randomAlphabet = VariableDraft.ALPHANUMERIC)
    EditableVariableType.CHOICE -> VariableDraft(kind, choiceOptions = listOf(ChoiceOption(yes), ChoiceOption(no)))
    EditableVariableType.UUID -> VariableDraft(kind)
    EditableVariableType.CONTACT -> VariableDraft(kind, contactField = "email")
    else -> null
}

/** A one-tap preset. [insertNow] false means the preset only fills the options below. */
private data class VariableShortcut(
    val title: String,
    val sample: String,
    val draft: VariableDraft,
    val insertNow: Boolean = true,
)

/**
 * Full-width sheet to create or edit one variable of an editable type.
 *
 * The top shows one-tap presets with their live result. Everything else sits under
 * "Personalizar", collapsed when presets exist. Callers pass only variables for which
 * [VariableDraft.fromVariable] is non-null.
 *
 * [onSave] receives the original variable (null when creating), the rebuilt variable and the
 * scope the user picked. A preset chosen while creating saves at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TemplateVariableSheet(
    variable: TemplateVariable?,
    initialKind: EditableVariableType = EditableVariableType.TEXT,
    initialGlobal: Boolean,
    reservedVariables: List<TemplateVariable>,
    snippets: List<TextMatch>,
    onDismiss: () -> Unit,
    onSave: (original: TemplateVariable?, updated: TemplateVariable, global: Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val clipboardPlaceholder = stringResource(R.string.editor_preview_clipboard)
    val initialType = variable?.let { EditableVariableType.fromType(it.type) } ?: initialKind
    var kind by remember(variable, initialKind) { mutableStateOf(initialType) }
    var draft by remember(variable, kind) {
        mutableStateOf(
            variable
                ?.takeIf { EditableVariableType.fromType(it.type) == kind }
                ?.let { VariableDraft.fromVariable(it) }
                ?: VariableDraft(kind),
        )
    }
    var name by remember(variable) { mutableStateOf(variable?.name.orEmpty()) }
    var global by remember(variable, initialGlobal) { mutableStateOf(initialGlobal) }
    var injectVars by remember(variable) { mutableStateOf(variable?.injectVars ?: true) }

    val shortcuts = shortcutsFor(kind)
    var customizeOpen by remember(variable, kind) { mutableStateOf(variable != null || shortcuts.isEmpty()) }

    val showKindSwitch = variable == null && (kind == EditableVariableType.CHOICE || kind == EditableVariableType.FORM)
    val reservedNames = reservedVariables
        .filterNot { it.name == variable?.name }
        .map { it.name.lowercase(Locale.ROOT) }
        .toSet()
    val finalName = name.trim().ifBlank { uniqueVariableName(kind.defaultName, reservedNames) }
    val nameValid = name.isBlank() || isEspansoWord(name.trim())
    val duplicate = finalName.lowercase(Locale.ROOT) in reservedNames
    val updated = draft.toVariable(finalName, variable, injectVars)
    val preview = TemplatePreview.render(
        template = "{{${updated.name}}}",
        variables = listOf(updated),
        snippets = snippets,
        clipboardText = clipboardPlaceholder,
    )
    val canSave = nameValid && !duplicate && draft.isValid()

    fun save(value: VariableDraft) {
        onSave(variable, value.toVariable(finalName, variable, injectVars), global)
    }

    fun pick(shortcut: VariableShortcut) {
        if (shortcut.insertNow && variable == null) {
            save(shortcut.draft)
        } else {
            draft = shortcut.draft
            if (!shortcut.insertNow) customizeOpen = true
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = Dp.Unspecified,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                if (variable == null) {
                    stringResource(R.string.editor_new_variable_title, kind.label())
                } else {
                    stringResource(R.string.editor_edit_variable_title, "{{${variable.name}}}")
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )

            if (showKindSwitch) {
                val options = listOf(EditableVariableType.CHOICE, EditableVariableType.FORM)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = kind == option,
                            onClick = { kind = option },
                            shape = SegmentedButtonDefaults.itemShape(index, options.size),
                            icon = {},
                            label = { Text(option.label()) },
                        )
                    }
                }
            }

            if (shortcuts.isNotEmpty()) {
                ShortcutGrid(shortcuts, onPick = ::pick)
            }

            CustomizeHeader(open = customizeOpen, onToggle = { customizeOpen = !customizeOpen })
            if (customizeOpen) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    KindBody(kind, draft, finalName, snippets) { draft = it }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.filterNot(Char::isWhitespace) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.editor_name_optional)) },
                        supportingText = {
                            HelperText(
                                when {
                                    !nameValid -> stringResource(R.string.editor_name_invalid)
                                    duplicate -> stringResource(R.string.editor_name_duplicate)
                                    else -> stringResource(R.string.editor_name_help, finalName)
                                },
                            )
                        },
                        isError = !nameValid || duplicate,
                        singleLine = true,
                    )
                    ToggleRow(
                        title = stringResource(R.string.editor_global_title),
                        checked = global,
                        onChange = { global = it },
                    )
                    if (updated.paramsJson.contains("{{")) {
                        ToggleRow(
                            title = stringResource(R.string.editor_inject_title),
                            checked = injectVars,
                            onChange = { injectVars = it },
                        )
                    }
                }
            }

            ExamplePreview(preview)

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(
                            stringResource(R.string.editor_delete_variable),
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.editor_cancel)) }
                Button(enabled = canSave, onClick = { save(draft) }) {
                    Text(stringResource(if (variable == null) R.string.editor_insert else R.string.editor_save))
                }
            }
        }
    }
}

/** Presets for each type. Types without a preset return an empty list and show their options. */
@Composable
private fun shortcutsFor(kind: EditableVariableType): List<VariableShortcut> {
    val clipboard = stringResource(R.string.editor_preview_clipboard)
    return when (kind) {
        EditableVariableType.DATE -> {
            val format = localDateFormat()
            val nextWeekday = DayOfWeek.MONDAY.getDisplayName(TextStyle.FULL, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
            listOf(
                dateShortcut(stringResource(R.string.editor_date_today), DatePreset.TODAY, format, clipboard),
                dateShortcut(stringResource(R.string.editor_date_tomorrow), DatePreset.TOMORROW, format, clipboard),
                dateShortcut(
                    stringResource(R.string.editor_shortcut_next_weekday, nextWeekday),
                    DatePreset.NEXT_WEEKDAY,
                    format,
                    clipboard,
                ),
                dateShortcut(stringResource(R.string.editor_shortcut_in_week), DatePreset.IN_WEEKS, format, clipboard),
                dateShortcut(stringResource(R.string.editor_date_month_end), DatePreset.MONTH_END, format, clipboard),
            )
        }

        EditableVariableType.COUNTER -> listOf(
            counterShortcut(stringResource(R.string.editor_shortcut_counter_plain), 1, ""),
            counterShortcut(stringResource(R.string.editor_shortcut_counter_padded), 3, ""),
            counterShortcut(stringResource(R.string.editor_shortcut_counter_prefix), 0, "#"),
        )

        EditableVariableType.RANDOM -> listOf(
            randomShortcut(stringResource(R.string.editor_random_letters_numbers), VariableDraft.ALPHANUMERIC, clipboard),
            randomShortcut(stringResource(R.string.editor_random_numbers), DIGITS, clipboard),
            randomShortcut(stringResource(R.string.editor_random_letters), LETTERS, clipboard),
            VariableShortcut(
                title = stringResource(R.string.editor_shortcut_own_list),
                sample = stringResource(R.string.editor_shortcut_list_sample),
                draft = VariableDraft(kind, randomFromList = true),
                insertNow = false,
            ),
        )

        EditableVariableType.CHOICE -> {
            val yes = stringResource(R.string.editor_shortcut_yes)
            val no = stringResource(R.string.editor_shortcut_no)
            listOf(
                VariableShortcut(
                    title = stringResource(R.string.editor_shortcut_yes_no),
                    sample = "$yes / $no",
                    draft = VariableDraft(kind, choiceOptions = listOf(ChoiceOption(yes), ChoiceOption(no))),
                ),
                VariableShortcut(
                    title = stringResource(R.string.editor_shortcut_own_list),
                    sample = stringResource(R.string.editor_shortcut_list_sample),
                    draft = VariableDraft(kind),
                    insertNow = false,
                ),
            )
        }

        EditableVariableType.UUID -> listOf(
            uuidShortcut(stringResource(R.string.editor_uuid_full), UuidFormat.FULL, clipboard),
            uuidShortcut(stringResource(R.string.editor_uuid_short), UuidFormat.SHORT, clipboard),
            uuidShortcut(stringResource(R.string.editor_uuid_compact), UuidFormat.COMPACT, clipboard),
            uuidShortcut(stringResource(R.string.editor_uuid_upper), UuidFormat.UPPER, clipboard),
        )

        else -> emptyList()
    }
}

private fun dateShortcut(title: String, preset: DatePreset, format: String, clipboard: String): VariableShortcut {
    val spec = DatePreset.spec(preset, amount = 1L, weekday = DayOfWeek.MONDAY)
    val draft = VariableDraft(EditableVariableType.DATE, dateFormat = format, dateSpec = spec)
    return VariableShortcut(title, sampleOf(draft, clipboard), draft)
}

private fun counterShortcut(title: String, pad: Int, prefix: String): VariableShortcut {
    val draft = VariableDraft(EditableVariableType.COUNTER, counterPad = pad, counterPrefix = prefix)
    val sample = counterPreview(draft.counterStart, draft.counterStep, pad, prefix).joinToString(", ")
    return VariableShortcut(title, sample, draft)
}

private fun randomShortcut(title: String, alphabet: String, clipboard: String): VariableShortcut {
    val draft = VariableDraft(EditableVariableType.RANDOM, randomLength = 6, randomAlphabet = alphabet)
    return VariableShortcut(title, sampleOf(draft, clipboard), draft)
}

private fun uuidShortcut(title: String, format: UuidFormat, clipboard: String): VariableShortcut {
    val draft = VariableDraft(EditableVariableType.UUID, uuidFormat = format)
    return VariableShortcut(title, sampleOf(draft, clipboard), draft)
}

/** What the draft produces, rendered with the real renderer. */
private fun sampleOf(draft: VariableDraft, clipboard: String): String =
    TemplatePreview.render(
        template = "{{v}}",
        variables = listOf(draft.toVariable("v", null, injectVars = true)),
        clipboardText = clipboard,
    )

@Composable
private fun ShortcutGrid(shortcuts: List<VariableShortcut>, onPick: (VariableShortcut) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shortcuts.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { shortcut ->
                    ShortcutTile(shortcut, Modifier.weight(1f)) { onPick(shortcut) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ShortcutTile(shortcut: VariableShortcut, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            Modifier
                .defaultMinSize(minHeight = 72.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                shortcut.title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                shortcut.sample,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CustomizeHeader(open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.Edit,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(12.dp))
        Text(
            stringResource(R.string.editor_customize),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Icon(
            if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = stringResource(if (open) R.string.editor_customize_less else R.string.editor_customize_more),
        )
    }
}

@Composable
private fun KindBody(
    kind: EditableVariableType,
    draft: VariableDraft,
    finalName: String,
    snippets: List<TextMatch>,
    onChange: (VariableDraft) -> Unit,
) {
    when (kind) {
        EditableVariableType.TEXT -> TextBody(draft, onChange)
        EditableVariableType.DATE -> DateBody(draft, onChange)
        EditableVariableType.CLIPBOARD -> HelperText(stringResource(R.string.editor_clipboard_help))
        EditableVariableType.RANDOM -> RandomBody(draft, onChange)
        EditableVariableType.CHOICE -> ChoiceBody(draft, onChange)
        EditableVariableType.FORM -> FormBody(draft, onChange)
        EditableVariableType.MATCH -> MatchBody(draft, snippets, onChange)
        EditableVariableType.COUNTER -> CounterBody(draft, finalName, onChange)
        EditableVariableType.UUID -> UuidBody(draft, onChange)
        EditableVariableType.CONTACT -> ContactBody(draft, finalName, onChange)
        EditableVariableType.PLUGIN -> PluginBody(draft, finalName, onChange)
    }
}

/** Switch row with a single title. The whole row toggles the value. */
@Composable
private fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Switch) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Name used when the user leaves the name empty; keeps the default name collision-free. */
internal fun uniqueVariableName(base: String, reservedNames: Set<String>): String {
    if (base.lowercase(Locale.ROOT) !in reservedNames) return base
    var index = 2
    while ("${base}_$index".lowercase(Locale.ROOT) in reservedNames) index++
    return "${base}_$index"
}
