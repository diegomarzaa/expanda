package dev.diego.expanda.ui.test

import android.graphics.Color as AndroidColor
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import dev.diego.expanda.ui.settings.ExpandableDetails
import kotlinx.coroutines.delay

enum class DiagnosticFieldType(@StringRes val labelRes: Int, val inputType: Int, val isPassword: Boolean = false) {
    TEXT(R.string.act_test_field_text, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES),
    URL(R.string.act_test_field_url, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI),
    DATE(R.string.act_test_field_date, InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE),
    EMAIL(R.string.act_test_field_email, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS),
    PASSWORD(R.string.act_test_field_password, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, isPassword = true),
}

/**
 * "Probar snippets": a large writing area that runs the real engine on what you type, with the
 * result underneath. Field type is an optional compact chip row; technical details stay folded.
 */
@Composable
fun TestScreen(
    serviceEnabled: Boolean,
    active: Boolean,
    matches: List<TextMatch> = emptyList(),
    settings: AppSettings = AppSettings(),
) {
    val connected by ExpansionAccessibilityService.isConnected.collectAsState()
    val live = serviceEnabled && connected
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
    var selectedFieldType by remember { mutableStateOf(DiagnosticFieldType.TEXT) }

    val coordinator = remember(app) {
        ExpansionCoordinator(
            counterProvider = app?.matchRepository?.let { repo -> { key, start, _ -> repo.peekCounterValue(key, start) } },
            pluginVariableResolver = app?.pluginRegistry?.let { reg -> reg::resolveVariable } ?: { _, _, _ -> null },
        )
    }

    val diagnosis: ExpansionDiagnosis = remember(currentText, currentCursor, selectedFieldType, settings, matches) {
        coordinator.diagnose(
            text = currentText,
            cursor = currentCursor.coerceIn(0, currentText.length),
            packageName = SIMULATED_APP,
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
        Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!live) {
            Text(
                stringResource(if (serviceEnabled) R.string.playground_service_disconnected else R.string.playground_service_disabled),
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DiagnosticFieldType.entries) { kind ->
                FilterChip(
                    selected = selectedFieldType == kind,
                    onClick = { selectedFieldType = kind },
                    label = { Text(stringResource(kind.labelRes)) },
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainer,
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
                        contentDescription = ctx.getString(R.string.act_test_editor_cd)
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

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                when {
                    diagnosis.matchedTrigger != null -> stringResource(R.string.act_test_status_match, diagnosis.matchedTrigger)
                    diagnosis.blockedReason != null -> stringResource(R.string.act_test_status_blocked, diagnosis.blockedReason)
                    else -> stringResource(R.string.act_test_status_waiting)
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            diagnosis.previewOutput?.let { out ->
                Text(
                    stringResource(R.string.act_test_preview, out),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = colors.primary,
                )
            }
        }

        ExpandableDetails(title = stringResource(R.string.act_test_details)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    stringResource(R.string.act_test_detail_delimiter, diagnosis.delimiterNote),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    stringResource(R.string.act_test_detail_scope, diagnosis.appScopeNote),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    stringResource(R.string.act_test_detail_write, diagnosis.replacementStrategy),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (diagnosis.variablesNote.isNotEmpty()) {
                    Text(
                        stringResource(R.string.act_test_detail_variables, diagnosis.variablesNote.joinToString()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (diagnosis.candidates.isNotEmpty() && diagnosis.matchedTrigger == null) {
                    Text(
                        stringResource(
                            R.string.act_test_detail_near,
                            minOf(diagnosis.candidates.size, 3),
                            diagnosis.candidates.take(3).joinToString("; ") { "${it.trigger.pattern}: ${it.failureReason}" },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private const val SIMULATED_APP = "dev.diego.expanda"
