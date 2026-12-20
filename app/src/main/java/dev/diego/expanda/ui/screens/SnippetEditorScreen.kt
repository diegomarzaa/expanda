package dev.diego.expanda.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.CaseMode
import dev.diego.expanda.data.EspansoCompatibility
import dev.diego.expanda.data.MatchOptions
import dev.diego.expanda.data.MatchTrigger
import dev.diego.expanda.data.TemplateSelectionMode
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.TriggerActivation
import dev.diego.expanda.data.TriggerKind
import dev.diego.expanda.data.UppercaseStyle
import dev.diego.expanda.engine.EditableVariableType
import dev.diego.expanda.engine.TemplatePreview
import dev.diego.expanda.engine.TemplateTokenEditor
import dev.diego.expanda.engine.TemplateTokenSpan
import dev.diego.expanda.engine.VariableDraft
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.ui.EspansoCheckPanel
import dev.diego.expanda.ui.labelRes
import dev.diego.expanda.ui.variables.HelperText
import dev.diego.expanda.ui.variables.TemplateVariableSheet
import dev.diego.expanda.ui.variables.TransformVariableSheet
import dev.diego.expanda.ui.variables.VariablesListDialog
import dev.diego.expanda.ui.variables.quickDefaultDraft
import dev.diego.expanda.ui.variables.uniqueVariableName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class VariableEditTarget(
    val variable: TemplateVariable,
    val global: Boolean,
)

/** [span] is null when a new capture is being inserted at the caret. */
private data class RegexCaptureEditTarget(
    val replacementIndex: Int,
    val span: TemplateTokenSpan?,
)

/** A failed save and the form it was attempted with; editing the form makes it stale. */
private data class SaveError(val form: TextMatch, val message: String)

/** Bottom sheets opened from the setting rows of the editor. */
private enum class EditorPanel { TAGS, NAME, ACTIVATION, OTHER_TRIGGERS, CASE, APPS, VARIANTS, ON_EXPANSION, ESPANSO }

/** The editable type behind an insert chip, or null for chips that insert text directly. */
private fun QuickInsert.editableKind(): EditableVariableType? = when (this) {
    QuickInsert.DATE -> EditableVariableType.DATE
    QuickInsert.COUNTER -> EditableVariableType.COUNTER
    QuickInsert.ASK -> EditableVariableType.CHOICE
    QuickInsert.RANDOM -> EditableVariableType.RANDOM
    QuickInsert.FORM -> EditableVariableType.FORM
    QuickInsert.MATCH -> EditableVariableType.MATCH
    QuickInsert.UUID -> EditableVariableType.UUID
    QuickInsert.CONTACT -> EditableVariableType.CONTACT
    QuickInsert.PLUGIN -> EditableVariableType.PLUGIN
    QuickInsert.TEXT -> EditableVariableType.TEXT
    else -> null
}

private val TEMPLATE_TOKEN = Regex("""\{\{[^{}]+\}\}|\$\|\$""")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SnippetEditorScreen(
    initial: TextMatch?,
    availableSnippets: List<TextMatch>,
    globalVariables: List<TemplateVariable>,
    onGlobalVariablesChanged: (List<TemplateVariable>) -> Unit,
    snackbarHostState: SnackbarHostState,
    activePluginIds: Set<String> = emptySet(),
    captureTargets: List<CaptureTargetConfig> = emptyList(),
    onSaveCaptureTargets: (List<CaptureTargetConfig>) -> Unit = {},
    /** Starts a new snippet that only saves its text in this destination. */
    initialCaptureTargetId: String? = null,
    /** Capitals rule of a new snippet. */
    newSnippetCase: CaseMode = CaseMode.ANY,
    /** Triggers already in use, so a new note destination cannot take one of them. */
    reservedTriggers: Collection<String> = emptyList(),
    onSaveImageBytes: ((String, ByteArray) -> Result<String>)? = null,
    initialReplacement: String? = null,
    onDismiss: () -> Unit,
    onSave: (match: TextMatch, onError: (String) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardPlaceholder = stringResource(R.string.editor_preview_clipboard)
    val noneLabel = stringResource(R.string.editor_value_none)
    val regexLabel = stringResource(R.string.editor_regex_title)
    val yesLabel = stringResource(R.string.editor_shortcut_yes)
    val noLabel = stringResource(R.string.editor_shortcut_no)

    var triggerText by remember(initial) { mutableStateOf(initial?.trigger.orEmpty()) }
    var triggerKind by remember(initial) { mutableStateOf(initial?.triggers?.firstOrNull()?.kind ?: TriggerKind.TEXT) }
    var otherTriggers by remember(initial) {
        mutableStateOf(
            initial?.triggers?.drop(1)?.joinToString("\n") {
                if (it.kind == TriggerKind.REGEX) "regex:${it.pattern}" else it.pattern
            }.orEmpty(),
        )
    }
    var replacementFields by remember(initial) {
        mutableStateOf(
            initial?.replacements.orEmpty()
                .ifEmpty { listOf(initialReplacement.orEmpty()) }
                .map(::TextFieldValue),
        )
    }
    var selectionMode by remember(initial) { mutableStateOf(initial?.selectionMode ?: TemplateSelectionMode.FIRST) }
    var enabled by remember(initial) { mutableStateOf(initial?.enabled ?: true) }
    var label by remember(initial) { mutableStateOf(initial?.label.orEmpty()) }
    var comment by remember(initial) { mutableStateOf(initial?.comment.orEmpty()) }
    var tags by remember(initial) { mutableStateOf(initial?.tags.orEmpty()) }
    var instant by remember(initial) {
        mutableStateOf(initial?.options?.activation?.let { it == TriggerActivation.IMMEDIATE } ?: true)
    }
    var caseMode by remember(initial) { mutableStateOf(initial?.options?.caseMode ?: newSnippetCase) }
    var leftWord by remember(initial) { mutableStateOf(initial?.options?.leftWord ?: false) }
    var rightWord by remember(initial) { mutableStateOf(initial?.options?.rightWord ?: false) }
    var uppercaseStyle by remember(initial) {
        mutableStateOf(initial?.options?.uppercaseStyle ?: UppercaseStyle.CAPITALIZE)
    }
    var delimiters by remember(initial) { mutableStateOf(initial?.options?.delimiters ?: " \n\t.,!?;:") }
    var includedPackages by remember(initial) { mutableStateOf(initial?.includedPackages.orEmpty()) }
    var excludedPackages by remember(initial) { mutableStateOf(initial?.excludedPackages.orEmpty()) }
    var showIncludedApps by remember(initial) { mutableStateOf(false) }
    var showExcludedApps by remember(initial) { mutableStateOf(false) }
    var searchTerms by remember(initial) { mutableStateOf(initial?.searchTerms?.joinToString(", ").orEmpty()) }
    var variables by remember(initial) { mutableStateOf(initial?.vars.orEmpty()) }
    var variableEditTarget by remember(initial) { mutableStateOf<VariableEditTarget?>(null) }
    var readOnlyVariableTarget by remember(initial) { mutableStateOf<VariableEditTarget?>(null) }
    var captureEditTarget by remember(initial) { mutableStateOf<RegexCaptureEditTarget?>(null) }
    var createKind by remember(initial) { mutableStateOf<EditableVariableType?>(null) }
    var showInsertSheet by remember(initial) { mutableStateOf(false) }
    var showVariablesList by remember(initial) { mutableStateOf(false) }
    var activePanel by remember(initial) { mutableStateOf<EditorPanel?>(null) }
    var showDiscardDialog by remember(initial) { mutableStateOf(false) }
    var activeTemplateIndex by remember(initial) { mutableStateOf(0) }

    var imagePath by remember(initial) { mutableStateOf(initial?.imagePath) }
    var captureTargetId by remember(initial) { mutableStateOf(if (initial != null) initial.captureTargetId else initialCaptureTargetId) }
    var captureOnly by remember(initial) { mutableStateOf(initial?.captureOnly ?: (initialCaptureTargetId != null)) }

    val imagePluginActive = BuiltInPlugins.IMAGE_SNIPPETS in activePluginIds
    val quickCaptureActive = BuiltInPlugins.QUICK_CAPTURE in activePluginIds
    val onExpansionVisible = imagePluginActive || quickCaptureActive

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && onSaveImageBytes != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Could not read selected image")
                        val pngBytes = normalizeToPngBytes(rawBytes)
                        onSaveImageBytes.invoke(triggerText.ifBlank { label.ifBlank { "snippet" } }, pngBytes)
                            .getOrThrow()
                    }
                }
                res.fold(
                    onSuccess = { savedName -> imagePath = savedName },
                    onFailure = { err ->
                        snackbarHostState.showSnackbar(err.message ?: "Could not save PNG image")
                    },
                )
            }
        }
    }

    val portableTypes = EditableVariableType.entries.map { it.type }.toSet()
    val compatibilityWarnings = (
        initial?.compatibilityWarnings.orEmpty().filterNot { warning ->
            warning.startsWith("Variable type '") &&
                warning.contains("not executed", ignoreCase = true)
        } + variables.filterNot { it.type.lowercase() in portableTypes }.map { variable ->
            "Variable type '${variable.type}' is retained but is not executed on Android."
        }
        ).distinct()

    val captureCatalog = remember(triggerKind, triggerText) {
        if (triggerKind == TriggerKind.REGEX) regexCaptureCatalog(triggerText) else null
    }
    val regexError = triggerKind == TriggerKind.REGEX && captureCatalog?.error != null
    val availableTags = availableSnippets
        .flatMap { it.tags }
        .distinctBy(String::lowercase)
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
    val showReplacementSelection = hasMultipleConfiguredReplacements(replacementFields.map(TextFieldValue::text))
    val captureAvailable = triggerKind == TriggerKind.REGEX
    val allVariables = variables + globalVariables
    val tokenTransformation = templateTokenVisualTransformation(
        variables,
        globalVariables,
        captureCatalog?.namedCaptures.orEmpty(),
    )

    LaunchedEffect(showReplacementSelection) {
        if (!showReplacementSelection) selectionMode = TemplateSelectionMode.FIRST
    }

    fun updateReplacement(index: Int, value: TextFieldValue) {
        replacementFields = replacementFields.toMutableList().also { it[index] = value }
    }

    fun insertIntoActiveReplacement(token: String) {
        val index = activeTemplateIndex.coerceIn(0, replacementFields.lastIndex)
        val current = replacementFields.getOrNull(index) ?: return
        val result = TemplateTokenEditor.insert(
            current.text,
            current.selection.start,
            current.selection.end,
            token,
        )
        updateReplacement(index, TextFieldValue(result.text, TextRange(result.cursor)))
    }

    fun openVariableTarget(variable: TemplateVariable, global: Boolean) {
        if (VariableDraft.fromVariable(variable) != null) {
            variableEditTarget = VariableEditTarget(variable, global)
        } else {
            readOnlyVariableTarget = VariableEditTarget(variable, global)
        }
    }

    /** Applies a user edit to one text; a tapped variable or capture opens its editor. */
    fun editReplacement(index: Int, nextValue: TextFieldValue) {
        val replacement = replacementFields[index]
        val changed = atomicTemplateValueChange(replacement, nextValue)
        // The caret never rests inside a token: a tap on a pill lands inside it (see
        // TokenOffsetMap.toOriginal), opens that variable below and leaves the caret after it.
        val inside = if (changed.selection.collapsed) {
            TemplateTokenEditor.tokenContaining(changed.text, changed.selection.end)
        } else {
            null
        }
        val updated = if (inside != null) changed.copy(selection = TextRange(inside.endExclusive)) else changed
        updateReplacement(index, updated)
        if (
            inside != null &&
            changed.text == replacement.text
        ) {
            val name = TemplateTokenEditor.variableNameAt(changed.text, changed.selection.end)
            val localVariable = variables.firstOrNull { it.name == name }
            val globalVariable = globalVariables.firstOrNull { it.name == name }
            val capture = if (triggerKind == TriggerKind.REGEX) {
                TemplateTokenEditor.captureReferenceAt(
                    changed.text,
                    changed.selection.end,
                    captureCatalog?.namedCaptures.orEmpty(),
                )
            } else {
                null
            }
            when {
                localVariable != null -> openVariableTarget(localVariable, global = false)
                globalVariable != null -> openVariableTarget(globalVariable, global = true)
                capture != null -> captureEditTarget = RegexCaptureEditTarget(index, capture)
            }
        }
    }

    fun insertClipboard() {
        val existing = allVariables.firstOrNull { it.type.equals("clipboard", ignoreCase = true) }
        if (existing != null) {
            insertIntoActiveReplacement("{{${existing.name}}}")
        } else {
            val clipboard = TemplateVariable(
                name = uniqueVariableName("clipboard", allVariables.map { it.name.lowercase() }.toSet()),
                type = EditableVariableType.CLIPBOARD.type,
                paramsJson = "{}",
                injectVars = true,
            )
            variables = variables + clipboard
            insertIntoActiveReplacement("{{${clipboard.name}}}")
        }
    }

    /** Creates a variable from [draft] with its default name and inserts it at the caret. */
    fun insertNewVariable(draft: VariableDraft) {
        val name = uniqueVariableName(draft.type.defaultName, allVariables.map { it.name.lowercase() }.toSet())
        val created = draft.toVariable(name, null, injectVars = true)
        variables = variables + created
        insertIntoActiveReplacement("{{${created.name}}}")
    }

    /** A tap opens the chip's sheet (or inserts a plain token); a long press uses the default values. */
    fun quickInsert(option: QuickInsert, longPress: Boolean) {
        val kind = option.editableKind()
        when {
            option == QuickInsert.CURSOR -> insertIntoActiveReplacement("\$|\$")
            option == QuickInsert.CLIPBOARD -> insertClipboard()
            option == QuickInsert.NEWLINE -> insertIntoActiveReplacement("\n")
            option == QuickInsert.CAPTURE -> captureEditTarget = RegexCaptureEditTarget(activeTemplateIndex, null)
            option == QuickInsert.TRANSFORM -> showInsertSheet = true
            option == QuickInsert.SAVED -> showVariablesList = true
            kind == null -> Unit
            else -> {
                val preset = if (longPress) quickDefaultDraft(kind, yesLabel, noLabel) else null
                if (preset != null) insertNewVariable(preset) else createKind = kind
            }
        }
    }

    fun rewriteVariableReferences(oldName: String, newName: String?) {
        replacementFields = replacementFields.map { field ->
            val rewritten = TemplateTokenEditor.rewriteVariableReferences(
                text = field.text,
                oldName = oldName,
                newName = newName,
                selectionStart = field.selection.start,
                selectionEnd = field.selection.end,
            )
            TextFieldValue(
                text = rewritten.text,
                selection = TextRange(rewritten.selectionStart, rewritten.selectionEnd),
            )
        }
    }

    /** Keeps a variable in the list it belongs to, moving it between local and global scope if needed. */
    fun storeVariable(original: TemplateVariable?, wasGlobal: Boolean, updated: TemplateVariable, nowGlobal: Boolean) {
        val sameScope = original != null && wasGlobal == nowGlobal
        if (nowGlobal) {
            onGlobalVariablesChanged(
                if (sameScope) {
                    globalVariables.map { if (it.name == original?.name) updated else it }
                } else {
                    globalVariables.filterNot { it.name == original?.name } + updated
                },
            )
            if (!sameScope) variables = variables.filterNot { it.name == original?.name }
        } else {
            variables = if (sameScope) {
                variables.map { if (it.name == original?.name) updated else it }
            } else {
                variables.filterNot { it.name == original?.name } + updated
            }
            if (!sameScope && original != null) {
                onGlobalVariablesChanged(globalVariables.filterNot { it.name == original.name })
            }
        }
    }

    fun deleteVariable(variable: TemplateVariable, global: Boolean) {
        if (global) {
            onGlobalVariablesChanged(globalVariables.filterNot { it.name == variable.name })
        } else {
            variables = variables.filterNot { it.name == variable.name }
        }
        rewriteVariableReferences(variable.name, null)
    }

    /** The snippet as it would be saved with the current form values. */
    fun buildMatch(): TextMatch {
        val replacements = replacementFields.map { it.text }
        val caseOptions = MatchOptions(
            activation = if (instant) TriggerActivation.IMMEDIATE else TriggerActivation.DELIMITER,
            delimiters = delimiters,
            leftWord = leftWord,
            rightWord = rightWord,
            uppercaseStyle = uppercaseStyle,
        ).withCase(caseMode)
        return (initial ?: TextMatch(
            triggers = listOf(MatchTrigger(triggerText.trim())),
            replacements = replacements,
        )).copy(
            triggers = buildList {
                add(MatchTrigger(triggerText.trim(), triggerKind))
                otherTriggers.lineSequence().map(String::trim).filter(String::isNotBlank)
                    .forEach { value ->
                        if (value.startsWith("regex:")) {
                            value.removePrefix("regex:").takeIf(String::isNotBlank)
                                ?.let { add(MatchTrigger(it, TriggerKind.REGEX)) }
                        } else {
                            add(MatchTrigger(value, TriggerKind.TEXT))
                        }
                    }
            },
            replacements = replacements,
            selectionMode = if (showReplacementSelection) selectionMode else TemplateSelectionMode.FIRST,
            enabled = enabled,
            label = label,
            comment = comment.trim().ifBlank { null },
            tags = tags,
            searchTerms = searchTerms.split(',').map(String::trim).filter(String::isNotBlank).toSet(),
            vars = variables,
            compatibilityWarnings = compatibilityWarnings,
            includedPackages = includedPackages,
            excludedPackages = excludedPackages,
            options = caseOptions,
            imagePath = imagePath?.takeIf(String::isNotBlank),
            captureTargetId = captureTargetId?.takeIf(String::isNotBlank),
            captureOnly = captureOnly && !captureTargetId.isNullOrBlank(),
            // intentAction is kept as stored: the automation bridge has no editor any more.
        )
    }

    // Snapshot of the form as it opened; any difference counts as an unsaved change.
    // Timestamps default to "now" in TextMatch, so they are ignored when comparing.
    val baseline = remember(initial) { buildMatch().copy(createdAt = 0L, updatedAt = 0L) }
    val currentForm = buildMatch().copy(createdAt = 0L, updatedAt = 0L)
    val isDirty = currentForm != baseline
    val espansoCheck = EspansoCompatibility.check(currentForm, globalVariables)
    var saveError by remember(initial) { mutableStateOf<SaveError?>(null) }
    val visibleSaveError = saveError?.takeIf { it.form == currentForm }?.message

    fun save() {
        saveError = null
        val match = buildMatch()
        val form = match.copy(createdAt = 0L, updatedAt = 0L)
        onSave(match) { message -> saveError = SaveError(form, message) }
    }

    fun requestClose() {
        if (isDirty) showDiscardDialog = true else onDismiss()
    }

    BackHandler { requestClose() }

    val canSave = triggerText.isNotBlank() && (
        replacementFields.firstOrNull()?.text?.isNotEmpty() == true ||
            !imagePath.isNullOrBlank() ||
            !initial?.intentAction.isNullOrBlank()
        )

    val previewSource = replacementFields.firstOrNull { it.text.isNotBlank() }?.text.orEmpty()
    val previewText = remember(previewSource, allVariables, availableSnippets, clipboardPlaceholder) {
        if (TEMPLATE_TOKEN.containsMatchIn(previewSource)) {
            TemplatePreview.render(
                template = previewSource,
                variables = allVariables,
                snippets = availableSnippets.filterNot { snippet -> snippet.id == initial?.id },
                clipboardText = clipboardPlaceholder,
            )
        } else {
            ""
        }
    }

    val activationSummary = if (instant) {
        stringResource(R.string.editor_opt_instant)
    } else {
        stringResource(R.string.editor_opt_after_separator)
    }
    val caseSummary = stringResource(
        when (caseMode) {
            CaseMode.COPY -> R.string.editor_case_copy
            CaseMode.EXACT -> R.string.editor_case_exact
            CaseMode.ANY -> R.string.editor_case_any
        },
    )
    val appsSummary = when {
        includedPackages.isNotEmpty() -> stringResource(R.string.editor_scope_count_only, includedPackages.size)
        excludedPackages.isNotEmpty() -> stringResource(R.string.editor_scope_count_except, excludedPackages.size)
        else -> stringResource(R.string.editor_scope_all)
    }
    val variantsSummary = if (replacementFields.size > 1) {
        stringResource(R.string.editor_variants_count, replacementFields.size)
    } else {
        stringResource(R.string.editor_variants_single)
    }
    val expansionSummary = onExpansionSummary(
        activePluginIds = activePluginIds,
        imagePath = imagePath,
        captureTargets = captureTargets,
        captureTargetId = captureTargetId,
    )
    val otherTriggerCount = otherTriggers.lineSequence().count { it.isNotBlank() }
    val otherTriggersSummary = if (otherTriggerCount == 0) {
        noneLabel
    } else {
        pluralStringResource(R.plurals.editor_triggers_count, otherTriggerCount, otherTriggerCount)
    }

    // The IME is padded once, on the list below. The Scaffold reserves system bars and cutouts only;
    // counting the keyboard here as well would add a second, keyboard-sized gap.
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(stringResource(if (initial == null) R.string.editor_title_new else R.string.editor_title_edit))
                    },
                    navigationIcon = {
                        IconButton(onClick = ::requestClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.editor_back))
                        }
                    },
                    actions = {
                        TextButton(
                            enabled = canSave,
                            onClick = ::save,
                        ) {
                            Text(stringResource(R.string.editor_save), fontWeight = FontWeight.SemiBold)
                        }
                    },
                )
                // Kept under the top bar: a snackbar can end up behind the keyboard, and it disappears.
                visibleSaveError?.let { message -> SaveErrorBanner(message) }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (compatibilityWarnings.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.editor_compat_title),
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        compatibilityWarnings.forEach { warning ->
                            Text(
                                "• $warning",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = triggerText,
                    onValueChange = { triggerText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.editor_trigger_label)) },
                    placeholder = { Text(stringResource(R.string.editor_trigger_placeholder)) },
                    supportingText = if (regexError) ({ Text(stringResource(R.string.editor_capture_invalid)) }) else null,
                    isError = regexError,
                    singleLine = true,
                    trailingIcon = {
                        IconToggleButton(
                            checked = triggerKind == TriggerKind.REGEX,
                            onCheckedChange = { enabledRegex ->
                                triggerKind = if (enabledRegex) TriggerKind.REGEX else TriggerKind.TEXT
                                if (enabledRegex) instant = true
                                // In a regex, capitals are part of the pattern: [A-Z] must keep its meaning.
                                if (enabledRegex && initial == null && caseMode == newSnippetCase) caseMode = CaseMode.EXACT
                            },
                            colors = IconButtonDefaults.iconToggleButtonColors(
                                checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.semantics { contentDescription = regexLabel },
                            content = {
                                Text(".*", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                            },
                        )
                    },
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TemplateTextField(
                        value = replacementFields[0],
                        onValueChange = { editReplacement(0, it) },
                        label = stringResource(R.string.editor_replacement_label),
                        visualTransformation = tokenTransformation,
                        minLines = 3,
                        onFocused = { activeTemplateIndex = 0 },
                    )
                    QuickInsertRow(captureAvailable = captureAvailable, onInsert = ::quickInsert)
                }
            }

            if (previewText.isNotBlank()) {
                item {
                    Text(
                        stringResource(R.string.editor_preview_arrow, previewText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { HorizontalDivider() }

            item {
                SwitchRow(
                    title = stringResource(R.string.editor_enabled_title),
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                )
            }

            item {
                SettingRow(
                    icon = Icons.Default.Label,
                    title = stringResource(R.string.editor_tags_title),
                    value = tags.sortedWith(String.CASE_INSENSITIVE_ORDER).joinToString(", ").ifBlank { noneLabel },
                    onClick = { activePanel = EditorPanel.TAGS },
                )
            }
            item {
                SettingRow(
                    icon = Icons.Default.Edit,
                    title = stringResource(R.string.editor_row_name),
                    value = listOf(label, comment).filter(String::isNotBlank).joinToString(" · ").ifBlank { noneLabel },
                    onClick = { activePanel = EditorPanel.NAME },
                )
            }
            item {
                SettingRow(
                    icon = Icons.Default.TouchApp,
                    title = stringResource(R.string.editor_row_activation),
                    value = activationSummary,
                    onClick = { activePanel = EditorPanel.ACTIVATION },
                )
            }
            item {
                SettingRow(
                    icon = Icons.Default.Keyboard,
                    title = stringResource(R.string.editor_row_other_triggers),
                    value = otherTriggersSummary,
                    onClick = { activePanel = EditorPanel.OTHER_TRIGGERS },
                )
            }
            item {
                SettingRow(
                    icon = Icons.Default.FormatSize,
                    title = stringResource(R.string.editor_opt_case),
                    value = caseSummary,
                    onClick = { activePanel = EditorPanel.CASE },
                )
            }
            item {
                SettingRow(
                    icon = Icons.Default.Apps,
                    title = stringResource(R.string.editor_opt_apps),
                    value = appsSummary,
                    onClick = { activePanel = EditorPanel.APPS },
                )
            }
            item {
                SettingRow(
                    icon = Icons.Default.Shuffle,
                    title = stringResource(R.string.editor_variants_title),
                    value = variantsSummary,
                    onClick = { activePanel = EditorPanel.VARIANTS },
                )
            }
            if (onExpansionVisible) {
                item {
                    SettingRow(
                        icon = Icons.Default.Bolt,
                        title = stringResource(R.string.editor_hooks_title),
                        value = expansionSummary,
                        onClick = { activePanel = EditorPanel.ON_EXPANSION },
                    )
                }
            }
            item {
                SettingRow(
                    icon = Icons.Default.Computer,
                    title = stringResource(R.string.esp_editor_row),
                    value = stringResource(espansoCheck.level.labelRes()),
                    onClick = { activePanel = EditorPanel.ESPANSO },
                )
            }
        }
    }

    when (activePanel) {
        EditorPanel.ESPANSO -> EditorBottomSheet(stringResource(R.string.esp_editor_row), { activePanel = null }) {
            EspansoCheckPanel(espansoCheck)
        }
        EditorPanel.TAGS -> EditorBottomSheet(stringResource(R.string.editor_tags_title), { activePanel = null }) {
            TagEditor(
                resetKey = initial?.id,
                availableTags = availableTags,
                selectedTags = tags,
                onTagsChanged = { tags = it },
            )
        }
        EditorPanel.NAME -> EditorBottomSheet(stringResource(R.string.editor_row_name), { activePanel = null }) {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.editor_name_optional)) },
                singleLine = true,
            )
            OutlinedTextField(
                value = comment,
                onValueChange = { comment = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.editor_comment_label)) },
                singleLine = true,
            )
            OutlinedTextField(
                value = searchTerms,
                onValueChange = { searchTerms = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.editor_opt_search_terms)) },
                singleLine = true,
            )
        }
        EditorPanel.ACTIVATION -> EditorBottomSheet(stringResource(R.string.editor_row_activation), { activePanel = null }) {
            ActivationPanel(
                immediate = instant,
                onImmediateChanged = { instant = it },
                delimiters = delimiters,
                onDelimitersChanged = { delimiters = it },
                leftWord = leftWord,
                onLeftWordChanged = { leftWord = it },
                rightWord = rightWord,
                onRightWordChanged = { rightWord = it },
            )
        }
        EditorPanel.OTHER_TRIGGERS -> EditorBottomSheet(stringResource(R.string.editor_row_other_triggers), { activePanel = null }) {
            OtherTriggersPanel(value = otherTriggers, onValueChange = { otherTriggers = it })
        }
        EditorPanel.CASE -> EditorBottomSheet(stringResource(R.string.editor_opt_case), { activePanel = null }) {
            CasePanel(
                mode = caseMode,
                onModeChanged = { caseMode = it },
                oneLetterTrigger = (otherTriggers.lines() + triggerText).any { it.count(Char::isLetter) == 1 },
                uppercaseStyle = uppercaseStyle,
                onUppercaseStyleChanged = { uppercaseStyle = it },
            )
        }
        EditorPanel.APPS -> EditorBottomSheet(stringResource(R.string.editor_opt_apps), { activePanel = null }) {
            AppsPanel(
                includedAppCount = includedPackages.size,
                excludedAppCount = excludedPackages.size,
                onClearAppScope = {
                    includedPackages = emptySet()
                    excludedPackages = emptySet()
                },
                onOpenIncludedApps = {
                    activePanel = null
                    showIncludedApps = true
                },
                onOpenExcludedApps = {
                    activePanel = null
                    showExcludedApps = true
                },
            )
        }
        EditorPanel.VARIANTS -> EditorBottomSheet(stringResource(R.string.editor_variants_title), { activePanel = null }) {
            VariantsPanel(
                replacements = replacementFields,
                visualTransformation = tokenTransformation,
                showSelection = showReplacementSelection,
                selectionMode = selectionMode,
                onSelectionModeChanged = { selectionMode = it },
                onReplacementChanged = { index, value -> editReplacement(index, value) },
                onReplacementFocused = { activeTemplateIndex = it },
                onRemoveReplacement = { index ->
                    replacementFields = replacementFields.toMutableList().also { it.removeAt(index) }
                    activeTemplateIndex = 0
                },
                onAddReplacement = {
                    replacementFields = replacementFields + TextFieldValue("")
                    activeTemplateIndex = replacementFields.lastIndex
                },
            )
        }
        EditorPanel.ON_EXPANSION -> EditorBottomSheet(stringResource(R.string.editor_hooks_title), { activePanel = null }) {
            OnExpansionPanel(
                activePluginIds = activePluginIds,
                imagePath = imagePath,
                canAttachImage = onSaveImageBytes != null,
                onAttachImage = { imagePicker.launch("image/*") },
                onClearImage = { imagePath = null },
                captureTargets = captureTargets,
                captureTargetId = captureTargetId,
                onCaptureTargetChanged = { captureTargetId = it },
                captureOnly = captureOnly,
                onCaptureOnlyChanged = { captureOnly = it },
                onSaveCaptureTargets = onSaveCaptureTargets,
                reservedTriggers = reservedTriggers,
            )
        }
        null -> Unit
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_body)) },
            confirmButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.editor_keep_editing))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.editor_discard), color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }

    if (showInsertSheet) {
        TransformVariableSheet(
            sourceNames = (allVariables.map { it.name } + captureCatalog?.namedCaptures.orEmpty()).distinct(),
            onInsert = ::insertIntoActiveReplacement,
            onDismiss = { showInsertSheet = false },
        )
    }

    if (showVariablesList) {
        VariablesListDialog(
            localVariables = variables,
            globalVariables = globalVariables,
            onDismiss = { showVariablesList = false },
            onInsert = { variable ->
                insertIntoActiveReplacement("{{${variable.name}}}")
                showVariablesList = false
            },
            onEdit = { variable, global ->
                showVariablesList = false
                openVariableTarget(variable, global)
            },
        )
    }

    createKind?.let { kind ->
        TemplateVariableSheet(
            variable = null,
            initialKind = kind,
            initialGlobal = false,
            reservedVariables = allVariables,
            snippets = availableSnippets.filterNot { it.id == initial?.id },
            onDismiss = { createKind = null },
            onSave = { _, updated, nowGlobal ->
                storeVariable(null, wasGlobal = false, updated = updated, nowGlobal = nowGlobal)
                insertIntoActiveReplacement("{{${updated.name}}}")
                createKind = null
            },
        )
    }

    readOnlyVariableTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { readOnlyVariableTarget = null },
            title = { Text("{{${target.variable.name}}}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(
                            R.string.editor_preserved_type,
                            target.variable.type,
                            stringResource(if (target.global) R.string.editor_scope_global else R.string.editor_scope_snippet),
                        ),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        target.variable.paramsJson,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                    HelperText(stringResource(R.string.editor_preserved_body))
                }
            },
            confirmButton = {
                TextButton(onClick = { readOnlyVariableTarget = null }) {
                    Text(stringResource(R.string.editor_ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        deleteVariable(target.variable, target.global)
                        readOnlyVariableTarget = null
                    },
                ) {
                    Text(stringResource(R.string.editor_remove), color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }

    variableEditTarget?.let { target ->
        TemplateVariableSheet(
            variable = target.variable,
            initialGlobal = target.global,
            reservedVariables = allVariables,
            snippets = availableSnippets.filterNot { it.id == initial?.id },
            onDismiss = { variableEditTarget = null },
            onSave = { original, updated, nowGlobal ->
                storeVariable(original, target.global, updated, nowGlobal)
                if (original != null && original.name != updated.name) {
                    rewriteVariableReferences(original.name, updated.name)
                }
                variableEditTarget = null
            },
            onDelete = {
                deleteVariable(target.variable, target.global)
                variableEditTarget = null
            },
        )
    }

    captureEditTarget?.let { target ->
        val existingSpan = target.span
        RegexCaptureEditorDialog(
            pattern = triggerText,
            initialReference = existingSpan?.token?.removePrefix("{{")?.removeSuffix("}}"),
            onDismiss = { captureEditTarget = null },
            onSave = { updatedReference ->
                if (existingSpan == null) {
                    insertIntoActiveReplacement("{{$updatedReference}}")
                } else {
                    val field = replacementFields.getOrNull(target.replacementIndex)
                    if (field != null && existingSpan.endExclusive <= field.text.length) {
                        val token = "{{$updatedReference}}"
                        val text = field.text.replaceRange(existingSpan.start, existingSpan.endExclusive, token)
                        updateReplacement(
                            target.replacementIndex,
                            TextFieldValue(text, TextRange(existingSpan.start + token.length)),
                        )
                    }
                }
                captureEditTarget = null
            },
            onDelete = existingSpan?.let { span ->
                {
                    val field = replacementFields.getOrNull(target.replacementIndex)
                    if (field != null && span.endExclusive <= field.text.length) {
                        val text = field.text.removeRange(span.start, span.endExclusive)
                        updateReplacement(target.replacementIndex, TextFieldValue(text, TextRange(span.start)))
                    }
                    captureEditTarget = null
                }
            },
        )
    }

    if (showIncludedApps) {
        AppExclusionPicker(
            title = stringResource(R.string.editor_scope_pick_only),
            selectedPackages = includedPackages,
            onDismiss = { showIncludedApps = false },
            onSave = {
                includedPackages = it
                excludedPackages = emptySet()
                showIncludedApps = false
            },
        )
    }

    if (showExcludedApps) {
        AppExclusionPicker(
            title = stringResource(R.string.editor_scope_pick_except),
            selectedPackages = excludedPackages,
            onDismiss = { showExcludedApps = false },
            onSave = {
                excludedPackages = it
                includedPackages = emptySet()
                showExcludedApps = false
            },
        )
    }
}

@Composable
private fun SaveErrorBanner(message: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .heightIn(max = 160.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(
            message,
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
