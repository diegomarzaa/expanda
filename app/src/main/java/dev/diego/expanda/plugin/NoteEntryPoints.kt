package dev.diego.expanda.plugin

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Shows or hides "Save to notes" in the selected text and share menus of other apps. */
class NoteEntryPoints(private val context: Context, private val registry: PluginRegistry) {
    suspend fun keepInSync() {
        combine(registry.plugins, registry.noteMenus) { _, menus ->
            if (registry.isEnabled(BuiltInPlugins.QUICK_CAPTURE)) menus else NoteMenus(selectedText = false, share = false)
        }.distinctUntilChanged().collect { menus ->
            show(SELECTED_TEXT, menus.selectedText)
            show(SHARE, menus.share)
        }
    }

    private fun show(alias: String, visible: Boolean) {
        val component = ComponentName(context.packageName, alias)
        val packageManager = context.packageManager
        // The manifest default is "visible", so it needs no explicit state.
        val wanted = if (visible) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        runCatching {
            if (packageManager.getComponentEnabledSetting(component) != wanted) {
                packageManager.setComponentEnabledSetting(component, wanted, PackageManager.DONT_KILL_APP)
            }
        }
    }

    private companion object {
        const val SELECTED_TEXT = "dev.diego.expanda.ui.notes.SaveSelectedText"
        const val SHARE = "dev.diego.expanda.ui.notes.SaveSharedText"
    }
}
