package dev.diego.expanda.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.diego.expanda.data.MatchOptions
import dev.diego.expanda.data.MatchTrigger
import dev.diego.expanda.data.TemplateSelectionMode
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.TriggerActivation
import dev.diego.expanda.data.TriggerKind
import dev.diego.expanda.data.UppercaseStyle
import dev.diego.expanda.engine.TemplateTokenEditor
import dev.diego.expanda.engine.TemplateTokenSpan
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.CaptureTargetConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private val VISUAL_EDITABLE_VARIABLE_TYPES = setOf("echo", "date", "choice", "random", "clipboard", "form", "match")
private val PORTABLE_VARIABLE_TYPES = VISUAL_EDITABLE_VARIABLE_TYPES + setOf("counter", "uuid", "contact", "plugin")

private data class VariableEditTarget(
    val variable: TemplateVariable,
    val global: Boolean,
)

private data class RegexCaptureEditTarget(
    val replacementIndex: Int,
    val span: TemplateTokenSpan,
)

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
    onSaveImageBytes: ((String, ByteArray) -> Result<String>)? = null,
    onDismiss: () -> Unit,
    onSave: (TextMatch) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
            initial?.replacements.orEmpty().ifEmpty { listOf("") }.map(::TextFieldValue),
        )
    }
    var selectionMode by remember(initial) { mutableStateOf(initial?.selectionMode ?: TemplateSelectionMode.FIRST) }
    var label by remember(initial) { mutableStateOf(initial?.label.orEmpty()) }
    var comment by remember(initial) { mutableStateOf(initial?.comment.orEmpty()) }
    var tags by remember(initial) { mutableStateOf(initial?.tags.orEmpty()) }
    var instant by remember(initial) {
        mutableStateOf(initial?.options?.activation?.let { it == TriggerActivation.IMMEDIATE } ?: true)
    }
    var caseSensitive by remember(initial) { mutableStateOf(initial?.options?.caseSensitive ?: true) }
    var leftWord by remember(initial) { mutableStateOf(initial?.options?.leftWord ?: false) }
    var rightWord by remember(initial) { mutableStateOf(initial?.options?.rightWord ?: false) }
    var propagateCase by remember(initial) { mutableStateOf(initial?.options?.propagateCase ?: false) }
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
    var showAdvanced by remember(initial) { mutableStateOf(false) }
    var activeTemplateIndex by remember(initial) { mutableStateOf<Int?>(null) }

    var imagePath by remember(initial) { mutableStateOf(initial?.imagePath) }
    var captureTargetId by remember(initial) { mutableStateOf(initial?.captureTargetId) }
    var intentAction by remember(initial) { mutableStateOf(initial?.intentAction.orEmpty()) }

    val imagePluginActive = BuiltInPlugins.IMAGE_SNIPPETS in activePluginIds
    val quickCaptureActive = BuiltInPlugins.QUICK_CAPTURE in activePluginIds
    val automationActive = BuiltInPlugins.AUTOMATION_BRIDGE in activePluginIds
    val showPluginHooks = imagePluginActive || quickCaptureActive || automationActive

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

    val compatibilityWarnings = (
        initial?.compatibilityWarnings.orEmpty().filterNot { warning ->
            warning.startsWith("Variable type '") &&
                warning.contains("not executed", ignoreCase = true)
        } + variables.filterNot { it.type.lowercase() in PORTABLE_VARIABLE_TYPES }.map { variable ->
            "Variable type '${variable.type}' is retained but is not executed on Android."
        }
    ).distinct()

    LaunchedEffect(caseSensitive) {
        if (caseSensitive) propagateCase = false
    }
    LaunchedEffect(propagateCase) {
        if (propagateCase) caseSensitive = false
    }

    val focusManager = LocalFocusManager.current
    val captureCatalog = remember(triggerKind, triggerText) {
        if (triggerKind == TriggerKind.REGEX) regexCaptureCatalog(triggerText) else null
    }
    val availableTags = availableSnippets
        .flatMap { it.tags }
        .distinctBy(String::lowercase)
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
    val showReplacementSelection = hasMultipleConfiguredReplacements(
        replacementFields.map(TextFieldValue::text),
    )

    BackHandler(onBack = onDismiss)

    LaunchedEffect(showReplacementSelection) {
        if (!showReplacementSelection) selectionMode = TemplateSelectionMode.FIRST
    }

    fun updateReplacement(index: Int, value: TextFieldValue) {
        replacementFields = replacementFields.toMutableList().also { it[index] = value }
    }

    fun insertIntoActiveReplacement(token: String) {
        val index = activeTemplateIndex ?: 0
        val current = replacementFields.getOrNull(index) ?: return
        val result = TemplateTokenEditor.insert(
            current.text,
            current.selection.start,
            current.selection.end,
            token,
        )
        updateReplacement(index, TextFieldValue(result.text, TextRange(result.cursor)))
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

    fun openVariableTarget(variable: TemplateVariable, global: Boolean) {
        val target = VariableEditTarget(variable, global)
        if (variable.type.lowercase() in VISUAL_EDITABLE_VARIABLE_TYPES) {
            variableEditTarget = target
        } else {
            readOnlyVariableTarget = target
        }
    }

    val canSave = triggerText.isNotBlank() && (
        replacementFields.firstOrNull()?.text?.isNotEmpty() == true ||
            !imagePath.isNullOrBlank() ||
            !captureTargetId.isNullOrBlank() ||
            intentAction.isNotBlank()
        )

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                        Text(
                            if (initial == null) "Create snippet" else "Edit snippet",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().imePadding()) {
                    activeTemplateIndex?.let { _ ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Text("Insert into replacement", style = MaterialTheme.typography.labelLarge)
                            TemplateTokenToolbar(
                                modifier = Modifier.fillMaxWidth(),
                                snippets = availableSnippets.filterNot { it.id == initial?.id },
                                variables = variables,
                                globalVariables = globalVariables,
                                onVariablesChanged = { variables = it },
                                onGlobalVariablesChanged = onGlobalVariablesChanged,
                                onVariableReferencesChanged = ::rewriteVariableReferences,
                                regexPattern = triggerText.takeIf { triggerKind == TriggerKind.REGEX },
                                onInsert = ::insertIntoActiveReplacement,
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        Button(
                            enabled = canSave,
                            onClick = {
                                val replacements = replacementFields.map { it.text }
                                val caseOptions = MatchOptions(
                                    activation = if (instant) TriggerActivation.IMMEDIATE else TriggerActivation.DELIMITER,
                                    delimiters = delimiters,
                                    caseSensitive = caseSensitive,
                                    leftWord = leftWord,
                                    rightWord = rightWord,
                                    propagateCase = propagateCase,
                                    uppercaseStyle = uppercaseStyle,
                                ).normalizedCase()
                                onSave(
                                    (initial ?: TextMatch(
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
                                        selectionMode = if (showReplacementSelection) {
                                            selectionMode
                                        } else {
                                            TemplateSelectionMode.FIRST
                                        },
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
                                        intentAction = intentAction.trim().ifBlank { null },
                                    ),
                                )
                            },
                        ) {
                            Icon(Icons.Default.Check, null)
                            Text("Save")
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (compatibilityWarnings.isNotEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "Espanso compatibility warning",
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
            }
            item {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    modifier = Modifier.fillMaxWidth().onFocusChanged {
                        if (it.isFocused) activeTemplateIndex = null
                    },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                )
            }
            item {
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    modifier = Modifier.fillMaxWidth().onFocusChanged {
                        if (it.isFocused) activeTemplateIndex = null
                    },
                    label = { Text("Comment / notes (optional)") },
                    singleLine = true,
                )
            }
            item {
                OutlinedTextField(
                    value = triggerText,
                    onValueChange = { triggerText = it },
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) activeTemplateIndex = null },
                    label = { Text(if (triggerKind == TriggerKind.REGEX) "Regex trigger" else "Trigger") },
                    singleLine = true,
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                                tooltip = { PlainTooltip { Text("Use regular expression matching") } },
                                state = rememberTooltipState(),
                            ) {
                                IconButton(
                                    onClick = {
                                        triggerKind = if (triggerKind == TriggerKind.REGEX) TriggerKind.TEXT else TriggerKind.REGEX
                                        if (triggerKind == TriggerKind.REGEX) instant = true
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = if (triggerKind == TriggerKind.REGEX) {
                                            "Regular expression trigger enabled"
                                        } else {
                                            "Use a regular expression trigger"
                                        }
                                    },
                                ) {
                                    Text(
                                        ".*",
                                        color = if (triggerKind == TriggerKind.REGEX) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (triggerKind == TriggerKind.REGEX) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                            IconButton(onClick = {
                                focusManager.clearFocus()
                                activeTemplateIndex = null
                                showAdvanced = !showAdvanced
                            }) {
                                Icon(
                                    if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    if (showAdvanced) "Hide matching options" else "Show matching options",
                                )
                            }
                        }
                    },
                )
            }
            if (showAdvanced) {
                item {
                    SnippetMatchingOptionsCard(
                        immediate = instant,
                        onImmediateChanged = { instant = it },
                        delimiters = delimiters,
                        onDelimitersChanged = { delimiters = it },
                        alternativeTriggers = otherTriggers,
                        onAlternativeTriggersChanged = { otherTriggers = it },
                        caseSensitive = caseSensitive,
                        propagateCase = propagateCase,
                        onCaseModeChanged = { newCaseSensitive, newPropagateCase ->
                            caseSensitive = newCaseSensitive
                            propagateCase = newPropagateCase
                        },
                        leftWord = leftWord,
                        onLeftWordChanged = { leftWord = it },
                        rightWord = rightWord,
                        onRightWordChanged = { rightWord = it },
                        uppercaseStyle = uppercaseStyle,
                        onUppercaseStyleChanged = { uppercaseStyle = it },
                        searchTerms = searchTerms,
                        onSearchTermsChanged = { searchTerms = it },
                        includedAppCount = includedPackages.size,
                        excludedAppCount = excludedPackages.size,
                        onClearAppScope = {
                            includedPackages = emptySet()
                            excludedPackages = emptySet()
                        },
                        onOpenIncludedApps = {
                            focusManager.clearFocus()
                            showIncludedApps = true
                        },
                        onOpenExcludedApps = {
                            focusManager.clearFocus()
                            showExcludedApps = true
                        },
                    )
                }
            }

            item {
                TagEditor(
                    resetKey = initial?.id,
                    availableTags = availableTags,
                    selectedTags = tags,
                    onTagsChanged = { tags = it },
                    onFocus = { activeTemplateIndex = null },
                )
            }

            item {
                Text("Replacements", style = MaterialTheme.typography.titleSmall)
            }
            itemsIndexed(replacementFields, key = { index, _ -> "replacement-$index" }) { index, replacement ->
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { nextValue ->
                        val updated = atomicTemplateValueChange(replacement, nextValue)
                        updateReplacement(index, updated)
                        if (
                            updated.text == replacement.text &&
                            updated.selection.collapsed &&
                            updated.selection != replacement.selection
                        ) {
                            val name = TemplateTokenEditor.variableNameAt(updated.text, updated.selection.end)
                            val localVariable = variables.firstOrNull { it.name == name }
                            val globalVariable = globalVariables.firstOrNull { it.name == name }
                            val capture = if (triggerKind == TriggerKind.REGEX) {
                                TemplateTokenEditor.captureReferenceAt(
                                    updated.text,
                                    updated.selection.end,
                                    captureCatalog?.namedCaptures.orEmpty(),
                                )
                            } else null
                            when {
                                localVariable != null -> openVariableTarget(localVariable, global = false)
                                globalVariable != null -> openVariableTarget(globalVariable, global = true)
                                capture != null -> captureEditTarget = RegexCaptureEditTarget(index, capture)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) activeTemplateIndex = index }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || !replacement.selection.collapsed) return@onPreviewKeyEvent false
                            val result = when (event.key) {
                                Key.Backspace -> TemplateTokenEditor.deleteBackward(replacement.text, replacement.selection.end)
                                Key.Delete -> TemplateTokenEditor.deleteForward(replacement.text, replacement.selection.end)
                                else -> return@onPreviewKeyEvent false
                            }
                            if (result.text == replacement.text) false else {
                                updateReplacement(index, TextFieldValue(result.text, TextRange(result.cursor)))
                                true
                            }
                        },
                    label = { Text("Replacement #${index + 1}") },
                    minLines = 3,
                    visualTransformation = templateTokenVisualTransformation(
                        variables,
                        globalVariables,
                        captureCatalog?.namedCaptures.orEmpty(),
                    ),
                    trailingIcon = if (replacementFields.size > 1) ({
                        IconButton(onClick = {
                            replacementFields = replacementFields.toMutableList().also { it.removeAt(index) }
                            activeTemplateIndex = null
                        }) { Icon(Icons.Default.Delete, "Delete replacement") }
                    }) else null,
                )
            }
            item {
                OutlinedButton(onClick = {
                    replacementFields = replacementFields + TextFieldValue("")
                    activeTemplateIndex = null
                }) {
                    Icon(Icons.Default.Add, null)
                    Text("Add replacement")
                }
            }
            if (showReplacementSelection) {
                item {
                    ReplacementSelectionCard(
                        selectionMode = selectionMode,
                        onSelectionModeChanged = { selectionMode = it },
                    )
                }
            }
            if (showPluginHooks) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                "Plugin hooks",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (imagePluginActive) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedButton(
                                        onClick = { imagePicker.launch("image/*") },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Default.Image, null)
                                        Text(
                                            if (imagePath.isNullOrBlank()) "  Attach PNG image"
                                            else "  $imagePath",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (!imagePath.isNullOrBlank()) {
                                        TextButton(onClick = { imagePath = null }) {
                                            Text("Clear")
                                        }
                                    }
                                }
                            }
                            if (quickCaptureActive && captureTargets.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Quick Capture target", style = MaterialTheme.typography.labelLarge)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        item {
                                            FilterChip(
                                                selected = captureTargetId.isNullOrBlank(),
                                                onClick = { captureTargetId = null },
                                                label = { Text("None") },
                                            )
                                        }
                                        items(captureTargets) { target ->
                                            FilterChip(
                                                selected = captureTargetId == target.id,
                                                onClick = { captureTargetId = target.id },
                                                label = { Text(target.name) },
                                            )
                                        }
                                    }
                                }
                            }
                            if (automationActive) {
                                OutlinedTextField(
                                    value = intentAction,
                                    onValueChange = { intentAction = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Automation Bridge action (optional)") },
                                    placeholder = { Text("tasker:MyTask or broadcast:pkg/action") },
                                    supportingText = {
                                        Text("Supports tasker:, broadcast:, activity:, or uri: schemes")
                                    },
                                    singleLine = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    readOnlyVariableTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { readOnlyVariableTarget = null },
            title = { Text("{{${target.variable.name}}}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Type: ${target.variable.type}" +
                            if (target.global) " (Global variable)" else " (Snippet variable)",
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        target.variable.paramsJson,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                    Text(
                        "This portable variable type is preserved verbatim on save and can be edited directly in Source.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { readOnlyVariableTarget = null }) { Text("OK") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (target.global) {
                            onGlobalVariablesChanged(
                                globalVariables.filterNot { it.name == target.variable.name },
                            )
                        } else {
                            variables = variables.filterNot { it.name == target.variable.name }
                        }
                        rewriteVariableReferences(target.variable.name, null)
                        readOnlyVariableTarget = null
                    },
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }

    variableEditTarget?.let { target ->
        TemplateVariableEditorDialog(
            variable = target.variable,
            initialGlobal = target.global,
            reservedVariables = variables + globalVariables,
            snippets = availableSnippets.filterNot { it.id == initial?.id },
            onDismiss = {
                variableEditTarget = null
            },
            onSave = { original, updated, saveAsGlobal ->
                when {
                    target.global && saveAsGlobal -> {
                        onGlobalVariablesChanged(
                            globalVariables.map {
                                if (it.name == original?.name) updated else it
                            },
                        )
                    }
                    !target.global && !saveAsGlobal -> {
                        variables = variables.map {
                            if (it.name == original?.name) updated else it
                        }
                    }
                    target.global && !saveAsGlobal -> {
                        onGlobalVariablesChanged(
                            globalVariables.filterNot {
                                it.name == original?.name
                            },
                        )
                        variables = variables + updated
                    }
                    !target.global && saveAsGlobal -> {
                        variables = variables.filterNot {
                            it.name == original?.name
                        }
                        onGlobalVariablesChanged(
                            globalVariables + updated,
                        )
                    }
                }

                if (
                    original != null &&
                    original.name != updated.name
                ) {
                    rewriteVariableReferences(
                        original.name,
                        updated.name,
                    )
                }

                variableEditTarget = null
            },
            onDelete = {
                if (target.global) {
                    onGlobalVariablesChanged(
                        globalVariables.filterNot {
                            it.name == target.variable.name
                        },
                    )
                } else {
                    variables = variables.filterNot {
                        it.name == target.variable.name
                    }
                }

                rewriteVariableReferences(
                    target.variable.name,
                    null,
                )

                variableEditTarget = null
            },
        )
    }

    captureEditTarget?.let { target ->
        val reference = target.span.token.removePrefix("{{").removeSuffix("}}")
        RegexCaptureEditorDialog(
            pattern = triggerText,
            initialReference = reference,
            onDismiss = { captureEditTarget = null },
            onSave = { updatedReference ->
                val field = replacementFields.getOrNull(target.replacementIndex)
                if (field != null && target.span.endExclusive <= field.text.length) {
                    val token = "{{$updatedReference}}"
                    val text = field.text.replaceRange(target.span.start, target.span.endExclusive, token)
                    updateReplacement(
                        target.replacementIndex,
                        TextFieldValue(text, TextRange(target.span.start + token.length)),
                    )
                }
                captureEditTarget = null
            },
            onDelete = {
                val field = replacementFields.getOrNull(target.replacementIndex)
                if (field != null && target.span.endExclusive <= field.text.length) {
                    val text = field.text.removeRange(target.span.start, target.span.endExclusive)
                    updateReplacement(
                        target.replacementIndex,
                        TextFieldValue(text, TextRange(target.span.start)),
                    )
                }
                captureEditTarget = null
            },
        )
    }

    if (showIncludedApps) {
        AppExclusionPicker(
            title = "Allow this snippet only in apps",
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
            title = "Exclude this snippet from apps",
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

private fun normalizeToPngBytes(rawBytes: ByteArray): ByteArray {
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

@Composable
private fun templateTokenVisualTransformation(
    variables: List<TemplateVariable>,
    globalVariables: List<TemplateVariable>,
    namedCaptures: Set<String> = emptySet(),
): VisualTransformation {
    val colors = MaterialTheme.colorScheme
    return VisualTransformation { text ->
        val display = text.text.toCharArray()
        val tokenMatches = Regex("\\$\\|\\$|\\{\\{[^{}]+\\}\\}|\\{[^{}]+\\}").findAll(text.text).toList()
        tokenMatches.forEach { match ->
            if (match.value.startsWith("{{")) {
                val expression = match.value.removePrefix("{{").removeSuffix("}}")
                val name = expression.substringBefore('|').substringBefore('.').trim()
                val variable = variables.firstOrNull { it.name == name }
                    ?: globalVariables.firstOrNull { it.name == name }
                if (variable != null) {
                    val label = "${variableTypeGlyph(variable.type)} $expression"
                        .padEnd(match.value.length)
                        .take(match.value.length)
                    label.forEachIndexed { index, char -> display[match.range.first + index] = char }
                } else if (expression.toIntOrNull() != null || expression in namedCaptures) {
                    val label = "# $expression".padEnd(match.value.length).take(match.value.length)
                    label.forEachIndexed { index, char -> display[match.range.first + index] = char }
                }
            }
        }
        val highlighted = AnnotatedString.Builder(String(display))
        tokenMatches.forEach { match ->
            if (TemplateTokenEditor.isTemplateToken(match.value)) {
                val expression = match.value.removePrefix("{{").removeSuffix("}}")
                val name = expression.substringBefore('|').substringBefore('.').trim()
                val global = globalVariables.any { it.name == name } && variables.none { it.name == name }
                highlighted.addStyle(
                    SpanStyle(
                        color = if (global) colors.onTertiaryContainer else colors.onSecondaryContainer,
                        background = if (global) colors.tertiaryContainer else colors.secondaryContainer,
                    ),
                    match.range.first,
                    match.range.last + 1,
                )
            }
        }
        TransformedText(highlighted.toAnnotatedString(), OffsetMapping.Identity)
    }
}

private fun variableTypeGlyph(type: String): String = when (type.lowercase()) {
    "echo" -> "T"
    "date" -> "◷"
    "clipboard" -> "▣"
    "random" -> "⤨"
    "choice" -> "≡"
    "form" -> "□"
    "match" -> "↪"
    "counter" -> "#"
    "uuid" -> "✦"
    "contact" -> "@"
    "plugin" -> "⚡"
    else -> "!"
}

@Composable
private fun TagEditor(
    resetKey: Long?,
    availableTags: List<String>,
    selectedTags: Set<String>,
    onTagsChanged: (Set<String>) -> Unit,
    onFocus: () -> Unit,
) {
    var input by remember(resetKey) { mutableStateOf("") }
    var inputVisible by remember(resetKey) { mutableStateOf(false) }
    val focusRequester = remember(resetKey) { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val suggestions = availableTags
        .filterNot { candidate -> selectedTags.any { it.equals(candidate, ignoreCase = true) } }
        .filter { input.isBlank() || it.contains(input.trim(), ignoreCase = true) }
        .take(8)

    fun closeInput() {
        inputVisible = false
        input = ""
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    fun addTag(raw: String) {
        val normalized = raw.trim().removePrefix("#").trim()
        if (normalized.isBlank()) return
        val canonical = availableTags.firstOrNull { it.equals(normalized, ignoreCase = true) } ?: normalized
        onTagsChanged(selectedTags.filterNot { it.equals(canonical, ignoreCase = true) }.toSet() + canonical)
        closeInput()
    }

    BackHandler(enabled = inputVisible) { closeInput() }
    LaunchedEffect(inputVisible) {
        if (inputVisible) focusRequester.requestFocus()
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Tags",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(end = 8.dp),
            )
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(selectedTags.sortedWith(String.CASE_INSENSITIVE_ORDER)) { tag ->
                    InputChip(
                        selected = true,
                        onClick = { onTagsChanged(selectedTags.filterNot { it.equals(tag, ignoreCase = true) }.toSet()) },
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .semantics { contentDescription = "Remove tag $tag" },
                        label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = { Icon(Icons.Default.Close, null) },
                    )
                }
            }
            if (!inputVisible) {
                IconButton(
                    onClick = { inputVisible = true },
                    modifier = Modifier.semantics { contentDescription = "Add tag" },
                ) {
                    Icon(Icons.Default.Add, null)
                }
            }
        }
        if (inputVisible) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onFocusChanged { if (it.isFocused) onFocus() },
                    label = { Text("Add tag") },
                    placeholder = { Text("Existing or new tag") },
                    leadingIcon = { Text("#") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addTag(input) }),
                )
                IconButton(
                    onClick = { addTag(input) },
                    enabled = input.trim().removePrefix("#").isNotBlank(),
                    modifier = Modifier.semantics { contentDescription = "Save tag" },
                ) {
                    Icon(Icons.Default.Check, null)
                }
                IconButton(
                    onClick = ::closeInput,
                    modifier = Modifier.semantics { contentDescription = "Cancel adding tag" },
                ) {
                    Icon(Icons.Default.Close, null)
                }
            }
            if (suggestions.isNotEmpty()) {
                LazyRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(suggestions) { tag ->
                        AssistChip(
                            onClick = { addTag(tag) },
                            label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        }
    }
}

private fun atomicTemplateValueChange(old: TextFieldValue, next: TextFieldValue): TextFieldValue {
    val oldCursor = old.selection.end
    val deletedBackwards = old.selection.collapsed && next.text.length == old.text.length - 1 &&
        next.selection.end == oldCursor - 1
    if (deletedBackwards && TemplateTokenEditor.tokenBefore(old.text, oldCursor) != null) {
        val result = TemplateTokenEditor.deleteBackward(old.text, oldCursor)
        return TextFieldValue(result.text, TextRange(result.cursor))
    }
    return next
}
