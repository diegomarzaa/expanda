package dev.diego.expanda.ui.variables

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.data.TemplateVariable
import dev.diego.expanda.engine.TemplatePreview

/** Text transforms offered by the sheet. Each is a pipe understood by the renderer. */
internal enum class TextTransform(val pipe: String, val labelRes: Int) {
    UPPER("upper", R.string.editor_transform_upper),
    LOWER("lower", R.string.editor_transform_lower),
    CAPITALIZE("capitalize", R.string.editor_transform_capitalize),
    TITLE("title", R.string.editor_transform_title_case),
    TRIM("trim", R.string.editor_transform_trim),
    SLUG("slug", R.string.editor_transform_slug),
    URL_ENCODE("url_encode", R.string.editor_transform_url),
    FIRST_LINE("first_line", R.string.editor_transform_first_line),
    TRUNCATE("truncate:40", R.string.editor_transform_truncate),
}

private sealed interface TransformStage {
    data object Pick : TransformStage
    data class Source(val transform: TextTransform) : TransformStage
}

/**
 * Full-width sheet that inserts `{{variable | transform}}` at the caret: first the transform,
 * then the variable it applies to. Reports the token through [onInsert] and closes itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransformVariableSheet(
    sourceNames: List<String>,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var stage by remember { mutableStateOf<TransformStage>(TransformStage.Pick) }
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
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            when (val current = stage) {
                TransformStage.Pick -> {
                    SheetHeader(stringResource(R.string.editor_row_transform), onBack = null)
                    TextTransform.entries.forEach { transform ->
                        val example = previewOf(
                            "{{x | ${transform.pipe}}}",
                            TemplateVariable("x", "echo", """{"echo":"hola mundo"}"""),
                        )
                        SheetItem(
                            title = stringResource(transform.labelRes),
                            example = example,
                            onClick = { stage = TransformStage.Source(transform) },
                        )
                    }
                }

                is TransformStage.Source -> {
                    SheetHeader(
                        stringResource(R.string.editor_transform_source),
                        onBack = { stage = TransformStage.Pick },
                    )
                    if (sourceNames.isEmpty()) {
                        HelperText(
                            stringResource(R.string.editor_transform_none),
                            Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        )
                    }
                    sourceNames.forEach { name ->
                        SheetItem(
                            title = "{{$name}}",
                            example = "{{$name | ${current.transform.pipe}}}",
                            onClick = {
                                onInsert("{{" + name + " | " + current.transform.pipe + "}}")
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, onBack: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.editor_back))
            }
        } else {
            Spacer(Modifier.size(48.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp).semantics { heading() },
        )
    }
}

@Composable
private fun SheetItem(title: String, example: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
        leadingContent = { Icon(Icons.Default.FormatSize, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(example, style = MaterialTheme.typography.bodySmall) },
    )
}

/** Renders a sample template with the real renderer. */
@Composable
private fun previewOf(template: String, variable: TemplateVariable): String =
    remember(template, variable) {
        TemplatePreview.render(template, listOf(variable))
    }
