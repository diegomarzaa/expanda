package dev.diego.expanda.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.ImageSnippetStore
import dev.diego.expanda.ui.variables.HelperText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Summary of the "On expansion" row: only the parts whose plugin is active are listed.
 * Returns the "None" label when nothing applies.
 */
@Composable
internal fun onExpansionSummary(
    activePluginIds: Set<String>,
    imagePath: String?,
    captureTargets: List<CaptureTargetConfig>,
    captureTargetId: String?,
): String {
    val parts = mutableListOf<String>()
    if (BuiltInPlugins.IMAGE_SNIPPETS in activePluginIds && !imagePath.isNullOrBlank()) {
        parts += stringResource(R.string.editor_summary_image)
    }
    if (BuiltInPlugins.QUICK_CAPTURE in activePluginIds) {
        captureTargets.firstOrNull { it.id == captureTargetId }?.let { parts += it.name }
    }
    return parts.joinToString(" · ").ifBlank { stringResource(R.string.editor_value_none) }
}

/**
 * Content of the "On expansion" bottom sheet. Only sections of active plugins are shown;
 * the caller hides the whole row when none of them is active.
 */
@Composable
internal fun OnExpansionPanel(
    activePluginIds: Set<String>,
    imagePath: String?,
    canAttachImage: Boolean,
    onAttachImage: () -> Unit,
    onClearImage: () -> Unit,
    captureTargets: List<CaptureTargetConfig>,
    captureTargetId: String?,
    onCaptureTargetChanged: (String?) -> Unit,
    onOpenPlugins: (() -> Unit)?,
) {
    if (BuiltInPlugins.IMAGE_SNIPPETS in activePluginIds) {
        ImageSection(
            imagePath = imagePath,
            canAttachImage = canAttachImage,
            onAttachImage = onAttachImage,
            onClearImage = onClearImage,
        )
    }
    if (BuiltInPlugins.QUICK_CAPTURE in activePluginIds) {
        CaptureSection(
            targets = captureTargets,
            selectedId = captureTargetId,
            onSelected = onCaptureTargetChanged,
            onOpenPlugins = onOpenPlugins,
        )
    }
}

@Composable
private fun ImageSection(
    imagePath: String?,
    canAttachImage: Boolean,
    onAttachImage: () -> Unit,
    onClearImage: () -> Unit,
) {
    val context = LocalContext.current
    val hasImage = !imagePath.isNullOrBlank()
    val thumbnail by produceState<ImageBitmap?>(null, imagePath) {
        value = if (imagePath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                ImageSnippetStore(context)
                    .resolveFile(imagePath)
                    ?.let { BitmapFactory.decodeFile(it.absolutePath) }
                    ?.asImageBitmap()
            }
        }
    }

    EditorPanelSection(stringResource(R.string.editor_hook_image_title)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasImage) {
                val bitmap = thumbnail
                if (bitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.editor_hook_image_preview),
                        modifier = Modifier.size(56.dp),
                    )
                } else {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(56.dp))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onAttachImage, enabled = canAttachImage) {
                    Text(stringResource(R.string.editor_hook_image_change))
                }
                TextButton(onClick = onClearImage) {
                    Text(stringResource(R.string.editor_hook_image_remove))
                }
            } else {
                TextButton(onClick = onAttachImage, enabled = canAttachImage) {
                    Icon(Icons.Default.Image, contentDescription = null)
                    Text(stringResource(R.string.editor_hook_image_attach), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun CaptureSection(
    targets: List<CaptureTargetConfig>,
    selectedId: String?,
    onSelected: (String?) -> Unit,
    onOpenPlugins: (() -> Unit)?,
) {
    EditorPanelSection(stringResource(R.string.editor_hook_capture_title)) {
        if (targets.isEmpty()) {
            HelperText(stringResource(R.string.editor_hook_capture_empty))
            if (onOpenPlugins != null) {
                TextButton(onClick = onOpenPlugins) { Text(stringResource(R.string.editor_hook_open_plugins)) }
            }
        } else {
            val current = selectedId?.takeIf { id -> targets.any { it.id == id } }
            val options = buildList<Pair<String?, String>> {
                add(null to stringResource(R.string.editor_value_none))
                targets.forEach { add(it.id to it.name) }
            }
            OptionDropdown(
                label = stringResource(R.string.editor_hook_capture_destination),
                options = options,
                selected = current,
                onSelected = onSelected,
            )
            if (current != null) {
                TextButton(onClick = { onSelected(null) }) {
                    Text(stringResource(R.string.editor_hook_capture_remove))
                }
            }
        }
    }
}
