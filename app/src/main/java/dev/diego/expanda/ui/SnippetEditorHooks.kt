package dev.diego.expanda.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.plugin.BuiltInPlugins
import dev.diego.expanda.plugin.CaptureTargetConfig
import dev.diego.expanda.plugin.ImageSnippetStore
import dev.diego.expanda.ui.notes.DestinationEditor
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
    captureOnly: Boolean,
    onCaptureOnlyChanged: (Boolean) -> Unit,
    onSaveCaptureTargets: (List<CaptureTargetConfig>) -> Unit,
    reservedTriggers: Collection<String>,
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
            saveOnly = captureOnly,
            onSaveOnlyChanged = onCaptureOnlyChanged,
            onSaveTargets = onSaveCaptureTargets,
            reservedTriggers = reservedTriggers,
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
    saveOnly: Boolean,
    onSaveOnlyChanged: (Boolean) -> Unit,
    onSaveTargets: (List<CaptureTargetConfig>) -> Unit,
    reservedTriggers: Collection<String>,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    EditorPanelSection(stringResource(R.string.editor_hook_capture_title)) {
        val options = buildList<Pair<String?, String>> {
            add(null to stringResource(R.string.editor_value_none))
            targets.forEach { add(it.id to it.name) }
        }
        val current = selectedId?.takeIf { id -> targets.any { it.id == id } }
        OptionDropdown(
            label = stringResource(R.string.editor_hook_capture_destination),
            options = options,
            selected = current,
            onSelected = onSelected,
        )
        TextButton(onClick = { creating = true }) { Text(stringResource(R.string.qn_new_destination)) }
        if (current != null) {
            Row(
                Modifier.fillMaxWidth().toggleable(saveOnly, role = Role.Switch, onValueChange = onSaveOnlyChanged),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.editor_hook_save_only))
                    HelperText(stringResource(R.string.editor_hook_save_only_body))
                }
                Switch(checked = saveOnly, onCheckedChange = null)
            }
        }
    }
    if (creating) DestinationEditor(
        initial = null,
        targets = targets,
        reservedTriggers = reservedTriggers,
        onDismiss = { creating = false },
        onSave = { updated ->
            onSaveTargets(updated)
            onSelected(updated.last().id)
            creating = false
        },
    )
}
