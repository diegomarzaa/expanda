package dev.diego.expanda.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DynamicForm
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.engine.EditableVariableType
import dev.diego.expanda.engine.TemplateTokenEditor
import dev.diego.expanda.engine.TemplateTokenSpan
import dev.diego.expanda.ui.variables.ExpandaSymbols
import dev.diego.expanda.ui.variables.SectionTitle
import dev.diego.expanda.ui.variables.TextTransform
import dev.diego.expanda.ui.variables.glyphForVariableType
import dev.diego.expanda.ui.variables.label
import java.io.ByteArrayOutputStream

/** Accepts PNG as is; decodes other formats and re-encodes them as PNG. */
internal fun normalizeToPngBytes(rawBytes: ByteArray): ByteArray {
    if (
        rawBytes.size >= 8 &&
        rawBytes[0] == 0x89.toByte() &&
        rawBytes[1] == 0x50.toByte() &&
        rawBytes[2] == 0x4E.toByte() &&
        rawBytes[3] == 0x47.toByte()
    ) {
        return rawBytes
    }
    val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
        ?: error("Unsupported image format; choose a PNG, JPEG, or WebP file")
    return try {
        ByteArrayOutputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG conversion failed" }
            out.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }
}

/** How one token is drawn: an icon, a short label, and whether it is a global variable. */
private class TokenLook(val glyph: String, val label: String, val global: Boolean) {
    val display: String
        get() = if (label.isEmpty()) " $glyph " else " $glyph $label "
}

private fun tokenLook(
    token: String,
    variables: List<TemplateVariable>,
    globalVariables: List<TemplateVariable>,
    typeLabels: Map<EditableVariableType, String>,
    transformLabels: Map<String, String>,
): TokenLook {
    if (token == "\$|\$") return TokenLook(ExpandaSymbols.CURSOR, "", global = false)
    val expression = token.removePrefix("{{").removeSuffix("}}").trim()
    val name = expression.substringBefore('|').substringBefore('.').trim()
    val pipe = expression.substringAfter('|', "").substringBefore('|').trim()
    val local = variables.firstOrNull { it.name == name }
    val global = globalVariables.firstOrNull { it.name == name }
    val variable = local ?: global
    val type = variable?.let { EditableVariableType.fromType(it.type) }
    val base = when {
        variable == null -> name
        type != null && variable.name == type.defaultName -> typeLabels[type].orEmpty()
        else -> name
    }
    val label = if (pipe.isEmpty()) base else "$base · ${transformLabels[pipe] ?: pipe}"
    return TokenLook(glyphForVariableType(type), label, global = local == null && global != null)
}

/**
 * Draws `{{variables}}` as compact pills (icon plus short label) and the cursor marker as an
 * icon. The caret maps to whole tokens, so it never stops inside one.
 */
@Composable
internal fun templateTokenVisualTransformation(
    variables: List<TemplateVariable>,
    globalVariables: List<TemplateVariable>,
    namedCaptures: Set<String> = emptySet(),
): VisualTransformation {
    val colors = MaterialTheme.colorScheme
    val typeLabels = EditableVariableType.entries.associateWith { it.label() }
    val transformLabels = TextTransform.entries.associate { it.pipe to stringResource(it.labelRes) }
    return VisualTransformation { text ->
        val tokens = TemplateTokenEditor.tokensIn(text.text)
        val looks = tokens.map { token ->
            tokenLook(token.token, variables, globalVariables, typeLabels, transformLabels)
        }
        val presentation = TemplateTokenEditor.presentation(text.text, tokens) { token ->
            tokenLook(token.token, variables, globalVariables, typeLabels, transformLabels).display
        }
        val styled = AnnotatedString.Builder(presentation.text)
        presentation.tokenRanges.forEachIndexed { index, range ->
            val look = looks[index]
            styled.addStyle(
                SpanStyle(
                    color = if (look.global) colors.onTertiaryContainer else colors.onSecondaryContainer,
                    background = if (look.global) colors.tertiaryContainer else colors.secondaryContainer,
                ),
                range.first,
                range.last + 1,
            )
            // The glyph sits right after the leading no-break space of the pill.
            styled.addStyle(SpanStyle(fontFamily = ExpandaSymbols.family), range.first + 1, range.first + 2)
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = presentation.offsets.toDisplay(offset)
            override fun transformedToOriginal(offset: Int): Int = presentation.offsets.toOriginal(offset)
        }
        TransformedText(styled.toAnnotatedString(), mapping)
    }
}

/** Keeps a whole `{{token}}` together when Backspace is pressed right after it. */
internal fun atomicTemplateValueChange(old: TextFieldValue, next: TextFieldValue): TextFieldValue {
    val oldCursor = old.selection.end
    val deletedBackwards = old.selection.collapsed && next.text.length == old.text.length - 1 &&
        next.selection.end == oldCursor - 1
    if (deletedBackwards && TemplateTokenEditor.tokenBefore(old.text, oldCursor) != null) {
        val result = TemplateTokenEditor.deleteBackward(old.text, oldCursor)
        return TextFieldValue(result.text, TextRange(result.cursor))
    }
    return next
}

/** Text area for a snippet text. Backspace right after a token removes the whole token. */
@Composable
internal fun TemplateTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
    visualTransformation: VisualTransformation,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    minLines: Int = 1,
    onFocused: () -> Unit = {},
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || !value.selection.collapsed) {
                    return@onPreviewKeyEvent false
                }
                val result = when (event.key) {
                    Key.Backspace -> TemplateTokenEditor.deleteBackward(value.text, value.selection.end)
                    Key.Delete -> TemplateTokenEditor.deleteForward(value.text, value.selection.end)
                    else -> return@onPreviewKeyEvent false
                }
                if (result.text == value.text) {
                    false
                } else {
                    onValueChange(TextFieldValue(result.text, TextRange(result.cursor)))
                    true
                }
            },
        label = { Text(label) },
        placeholder = if (placeholder != null) ({ Text(placeholder) }) else null,
        minLines = minLines,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
    )
}

/**
 * Insert actions offered as chips under the snippet text, most used first. A tap opens the
 * matching sheet or inserts at once; a long press inserts with the default values.
 */
internal enum class QuickInsert(val labelRes: Int, val icon: ImageVector) {
    DATE(R.string.editor_chip_date, Icons.Default.DateRange),
    CURSOR(R.string.editor_chip_cursor, Icons.Default.TouchApp),
    CLIPBOARD(R.string.editor_chip_clipboard, Icons.Default.ContentPaste),
    COUNTER(R.string.editor_chip_counter, Icons.Default.Numbers),
    ASK(R.string.editor_chip_ask, Icons.Default.Checklist),
    RANDOM(R.string.editor_chip_random, Icons.Default.Casino),
    FORM(R.string.editor_chip_form, Icons.Default.DynamicForm),
    MATCH(R.string.editor_chip_match, Icons.AutoMirrored.Filled.CallMerge),
    TRANSFORM(R.string.editor_chip_transform, Icons.Default.FormatSize),
    UUID(R.string.editor_chip_uuid, Icons.Default.Fingerprint),
    CONTACT(R.string.editor_chip_contact, Icons.Default.Contacts),
    PLUGIN(R.string.editor_chip_plugin, Icons.Default.Extension),
    TEXT(R.string.editor_chip_text, Icons.Default.TextFields),
    CAPTURE(R.string.editor_chip_capture, Icons.Default.DataObject),
    NEWLINE(R.string.editor_chip_newline, Icons.AutoMirrored.Filled.KeyboardReturn),
    SAVED(R.string.editor_chip_saved, Icons.AutoMirrored.Filled.ViewList),
}

/** Horizontal row of insert chips. [onInsert] receives the chip and whether it was a long press. */
@Composable
internal fun QuickInsertRow(captureAvailable: Boolean, onInsert: (QuickInsert, longPress: Boolean) -> Unit) {
    val visible = QuickInsert.entries.filter { it != QuickInsert.CAPTURE || captureAvailable }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(visible) { option ->
            QuickInsertChip(
                option = option,
                onClick = { onInsert(option, false) },
                onLongClick = { onInsert(option, true) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickInsertChip(option: QuickInsert, onClick: () -> Unit, onLongClick: () -> Unit) {
    val longHint = stringResource(R.string.editor_chip_long_hint)
    Surface(
        shape = SuggestionChipDefaults.shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.combinedClickable(
            role = Role.Button,
            onLongClickLabel = longHint,
            onLongClick = onLongClick,
            onClick = onClick,
        ),
    ) {
        Row(
            Modifier
                .defaultMinSize(minHeight = 40.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(option.icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(option.labelRes), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** One settings-style row: icon, title and current value. Opens a bottom sheet with the details. */
@Composable
internal fun SettingRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        headlineContent = { Text(title) },
        supportingContent = { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
    )
}

/**
 * Bottom sheet with a heading and a scrollable column of controls. The sheet adds no insets of
 * its own: the content pads itself for the navigation bar and the keyboard, once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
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
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

/** Switch row for a boolean option. The whole row toggles the value. */
@Composable
internal fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Switch) { onCheckedChange(!checked) },
        headlineContent = { Text(title) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
    )
}

/** Dropdown used for a single choice among a few options. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> OptionDropdown(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == selected }?.second.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelected(value)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** Titled group inside a bottom sheet. */
@Composable
internal fun EditorPanelSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title)
        content()
    }
}

/** Tags of a snippet: removable chips plus an inline field to add new ones. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagEditor(
    resetKey: Long?,
    availableTags: List<String>,
    selectedTags: Set<String>,
    onTagsChanged: (Set<String>) -> Unit,
) {
    var input by remember(resetKey) { mutableStateOf("") }
    var inputVisible by remember(resetKey) { mutableStateOf(false) }
    val focusRequester = remember(resetKey) { FocusRequester() }
    val addLabel = stringResource(R.string.editor_tag_add)
    val suggestions = availableTags
        .filterNot { candidate -> selectedTags.any { it.equals(candidate, ignoreCase = true) } }
        .filter { input.isBlank() || it.contains(input.trim(), ignoreCase = true) }
        .take(8)

    fun addTag(raw: String) {
        val normalized = raw.trim().removePrefix("#").trim()
        if (normalized.isBlank()) return
        val canonical = availableTags.firstOrNull { it.equals(normalized, ignoreCase = true) } ?: normalized
        onTagsChanged(selectedTags.filterNot { it.equals(canonical, ignoreCase = true) }.toSet() + canonical)
        input = ""
    }

    LaunchedEffect(inputVisible) {
        if (inputVisible) focusRequester.requestFocus()
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        selectedTags.sortedWith(String.CASE_INSENSITIVE_ORDER).forEach { tag ->
            val removeLabel = stringResource(R.string.editor_tag_remove, tag)
            InputChip(
                selected = true,
                onClick = { onTagsChanged(selectedTags.filterNot { it.equals(tag, ignoreCase = true) }.toSet()) },
                modifier = Modifier.semantics { contentDescription = removeLabel },
                label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = { Icon(Icons.Default.Close, null) },
            )
        }
        if (!inputVisible) {
            AssistChip(
                onClick = { inputVisible = true },
                modifier = Modifier.semantics { contentDescription = addLabel },
                label = { Text(addLabel) },
                leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) },
            )
        }
    }
    if (inputVisible) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            label = { Text(stringResource(R.string.editor_tag_input)) },
            placeholder = { Text(stringResource(R.string.editor_tag_input_hint)) },
            leadingIcon = { Text("#") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { addTag(input) }),
        )
        if (suggestions.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { tag ->
                    SuggestionChip(
                        onClick = { addTag(tag) },
                        label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}
