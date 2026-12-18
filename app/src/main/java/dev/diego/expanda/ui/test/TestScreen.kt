package dev.diego.expanda.ui.test

import android.graphics.Color as AndroidColor
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.diego.expanda.ExpandaApplication
import dev.diego.expanda.R
import dev.diego.expanda.data.AppSettings
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.service.ExpansionAccessibilityService
import dev.diego.expanda.service.ExpansionCoordinator
import dev.diego.expanda.service.ExpansionDiagnosis
import kotlinx.coroutines.delay

enum class DiagnosticFieldType(val label: String, val inputType: Int, val isPassword: Boolean = false) {
    TEXT("Text", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES),
    URL("URL", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI),
    DATE("Date", InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE),
    EMAIL("Email", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS),
    PASSWORD("Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, isPassword = true),
}

/**
 * Interactive testing & diagnostic playground.
 * Combines a real editable Android EditText (exercising the live AccessibilityService) with
 * real-time step-by-step diagnostics explaining why a trigger succeeds or fails — without
 * storing or logging text in password fields.
 */
@Composable
fun TestScreen(
    serviceEnabled: Boolean,
    active: Boolean,
    matches: List<TextMatch> = emptyList(),
    settings: AppSettings = AppSettings(),
) {
    val context = LocalContext.current
    val app = context.applicationContext as? ExpandaApplication
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val horizontalPadding = with(density) { 18.dp.roundToPx() }
    val verticalPadding = with(density) { 16.dp.roundToPx() }
    val textSizePx = with(density) { 16.sp.toPx() }

    var editor by remember { mutableStateOf<EditText?>(null) }
    var currentText by remember { mutableStateOf("") }
    var currentCursor by remember { mutableIntStateOf(0) }
    var simulatedApp by remember { mutableStateOf("dev.diego.expanda") }
    var selectedFieldType by remember { mutableStateOf(DiagnosticFieldType.TEXT) }

    val coordinator = remember(app) {
        ExpansionCoordinator(
            counterProvider = app?.matchRepository?.let { repo -> { key, start, _ -> repo.peekCounterValue(key, start) } },
            pluginVariableResolver = app?.pluginRegistry?.let { reg -> reg::resolveVariable } ?: { _, _, _ -> null },
        )
    }

    val diagnosis: ExpansionDiagnosis = remember(
        currentText,
        currentCursor,
        simulatedApp,
        selectedFieldType,
        settings,
        matches,
    ) {
        coordinator.diagnose(
            text = currentText,
            cursor = currentCursor.coerceIn(0, currentText.length),
            packageName = simulatedApp,
            inputType = selectedFieldType.inputType,
            nodeIsPassword = selectedFieldType.isPassword,
            settings = settings,
            matches = matches,
            isNativeEditor = true,
            supportsAccessibilityIme = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            clipboardPreview = app?.clipboardMonitor?.cachedText ?: "[clipboard sample]",
        )
    }

    LaunchedEffect(active, editor) {
        val currentEditor = editor ?: return@LaunchedEffect
        if (active) {
            delay(180)
            currentEditor.post {
                currentEditor.requestFocus()
                val keyboard = currentEditor.context.getSystemService(InputMethodManager::class.java)
                keyboard?.showSoftInput(currentEditor, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (serviceEnabled) colors.secondaryContainer else colors.errorContainer,
            ),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (serviceEnabled) Icons.Default.CheckCircle else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (serviceEnabled) colors.onSecondaryContainer else colors.onErrorContainer,
                )
                Text(
                    if (serviceEnabled) stringResource(R.string.playground_service_ready)
                    else stringResource(R.string.playground_service_disabled),
                    color = if (serviceEnabled) colors.onSecondaryContainer else colors.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DiagnosticFieldType.entries) { kind ->
                FilterChip(
                    selected = selectedFieldType == kind,
                    onClick = { selectedFieldType = kind },
                    label = { Text(kind.label) },
                )
            }
        }

        OutlinedTextField(
            value = simulatedApp,
            onValueChange = { simulatedApp = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.playground_simulated_app_label)) },
            singleLine = true,
        )

        Button(
            onClick = {
                editor?.post {
                    editor?.requestFocus()
                    editor?.postDelayed(
                        { ExpansionAccessibilityService.requestSuggestionOverlay() },
                        90L,
                    )
                }
            },
            enabled = serviceEnabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.AutoMirrored.Filled.ViewList, contentDescription = null)
            Text("  " + stringResource(R.string.playground_open_overlay))
        }

        Surface(
            modifier = Modifier.fillMaxWidth().height(180.dp),
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainer,
            tonalElevation = 1.dp,
        ) {
            AndroidView(
                factory = { ctx ->
                    EditText(ctx).apply {
                        editor = this
                        id = R.id.expanda_test_input
                        gravity = Gravity.TOP or Gravity.START
                        hint = ctx.getString(R.string.playground_editor_hint)
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        inputType = selectedFieldType.inputType
                        isSingleLine = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        contentDescription = "Expanda writing playground"
                        addTextChangedListener(object : TextWatcher {
                            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
                            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
                            override fun afterTextChanged(s: Editable?) {
                                val next = s?.toString().orEmpty()
                                currentText = if (selectedFieldType.isPassword) "*".repeat(next.length) else next
                                currentCursor = selectionEnd.takeIf { it >= 0 } ?: next.length
                            }
                        })
                    }
                },
                update = { currentEditor ->
                    editor = currentEditor
                    if (currentEditor.inputType != selectedFieldType.inputType) {
                        currentEditor.inputType = selectedFieldType.inputType
                    }
                    currentEditor.setTextColor(colors.onSurface.toArgb())
                    currentEditor.setHintTextColor(colors.onSurfaceVariant.toArgb())
                    currentEditor.highlightColor = colors.primary.copy(alpha = 0.24f).toArgb()
                    currentEditor.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
                    currentEditor.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        currentEditor.textCursorDrawable?.setTint(colors.primary.toArgb())
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (diagnosis.isSensitiveField) Icons.Default.Lock else Icons.Default.BugReport,
                        contentDescription = null,
                        tint = if (diagnosis.isSensitiveField || diagnosis.blockedReason != null) colors.tertiary else colors.primary,
                    )
                    Text(
                        stringResource(R.string.playground_diagnostics_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                HorizontalDivider()
                Text(
                    if (diagnosis.matchedTrigger != null) "Match: ${diagnosis.matchedTrigger}"
                    else "Status: ${diagnosis.blockedReason ?: "Waiting for trigger"}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text("Delimiter: ${diagnosis.delimiterNote}", style = MaterialTheme.typography.bodySmall)
                Text("App scope: ${diagnosis.appScopeNote}", style = MaterialTheme.typography.bodySmall)
                Text("Write strategy: ${diagnosis.replacementStrategy}", style = MaterialTheme.typography.bodySmall)
                if (diagnosis.variablesNote.isNotEmpty()) {
                    Text(
                        "Variables: ${diagnosis.variablesNote.joinToString()}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                diagnosis.previewOutput?.let { out ->
                    Text(
                        "Rendered preview: $out",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = colors.primary,
                    )
                }
                if (diagnosis.candidates.isNotEmpty() && diagnosis.matchedTrigger == null) {
                    Text(
                        "Near matches (${diagnosis.candidates.size}): " +
                            diagnosis.candidates.take(3).joinToString("; ") { "${it.trigger.pattern}: ${it.failureReason}" },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.EditNote, contentDescription = null, tint = colors.primary)
            Text(
                stringResource(R.string.playground_undo_tip),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
