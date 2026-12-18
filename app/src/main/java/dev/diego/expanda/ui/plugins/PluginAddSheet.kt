package dev.diego.expanda.ui.plugins

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.diego.expanda.R
import dev.diego.expanda.plugin.PluginCatalogEntry
import dev.diego.expanda.ui.settings.SettingsDivider
import dev.diego.expanda.ui.settings.SettingsRow

/**
 * "Add plugin" sheet: the three ways to bring plugins in. Recipes are not here; they are snippet
 * packs and live in Snippets.
 */
@Composable
internal fun PluginAddSheet(
    catalog: List<PluginCatalogEntry>,
    hasCatalog: Boolean,
    onInstallZip: () -> Unit,
    onImportCatalog: () -> Unit,
    onRemoveCatalog: () -> Unit,
    onOpenEntryDocs: (String) -> Unit,
    onOpenGuide: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text(
            text = stringResource(R.string.plg_add_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
        )
        SettingsRow(
            icon = Icons.Default.Download,
            title = stringResource(R.string.plg_add_zip),
            onClick = onInstallZip,
        )
        SettingsRow(
            icon = Icons.Default.Upload,
            title = stringResource(R.string.plg_add_catalog),
            summary = if (hasCatalog) {
                pluralStringResource(R.plurals.plg_catalog_count, catalog.size, catalog.size)
            } else {
                null
            },
            onClick = onImportCatalog,
        )
        catalog.forEach { entry ->
            val docs = entry.docsUrl
            SettingsRow(
                icon = Icons.Default.Info,
                title = entry.name,
                summary = if (entry.isCompatible) null else stringResource(R.string.plg_catalog_needs_update),
                enabled = docs != null,
                onClick = if (docs == null) null else ({ onOpenEntryDocs(docs) }),
            )
        }
        if (hasCatalog) {
            SettingsRow(
                icon = Icons.Default.Delete,
                title = stringResource(R.string.plg_catalog_remove),
                destructive = true,
                onClick = onRemoveCatalog,
            )
        }
        SettingsDivider()
        SettingsRow(
            icon = Icons.Default.Info,
            title = stringResource(R.string.plg_add_guide),
            onClick = onOpenGuide,
        )
    }
}
