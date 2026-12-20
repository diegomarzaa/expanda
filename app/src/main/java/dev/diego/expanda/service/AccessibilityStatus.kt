package dev.diego.expanda.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

object AccessibilityStatus {
    fun isEnabled(context: Context): Boolean = isListed(
        Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ),
        ComponentName(context, ExpansionAccessibilityService::class.java),
    )

    /**
     * Settings writes full class names, but Android rewrites the list with short ones
     * (`dev.diego.expanda/.service.…`), so entries are compared as components, not as text.
     */
    internal fun isListed(enabledServices: String?, expected: ComponentName): Boolean =
        enabledServices.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == expected }
}
