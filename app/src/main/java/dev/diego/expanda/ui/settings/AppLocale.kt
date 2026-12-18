package dev.diego.expanda.ui.settings

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Languages offered in Settings > General. The tag is the BCP-47 value stored by the app;
 * [nativeName] is shown as-is so every option is readable from any current language.
 */
enum class AppLanguage(val tag: String, val nativeName: String) {
    SYSTEM("", ""),
    ENGLISH("en", "English"),
    SPANISH("es", "Español"),
    FRENCH("fr", "Français"),
    GERMAN("de", "Deutsch"),
    PORTUGUESE_BRAZIL("pt-BR", "Português (Brasil)"),
    ;

    companion object {
        /** Unknown or missing stored values fall back to the system language. */
        fun fromStoredTag(raw: String?): AppLanguage = entries.firstOrNull { it.tag == raw } ?: SYSTEM

        /**
         * Maps a locale reported by the system (for example "en-US" or "pt-BR") to the closest
         * offered option. Regions that are not offered (such as pt-PT) resolve to [SYSTEM].
         */
        fun fromLocaleTag(raw: String?): AppLanguage {
            if (raw.isNullOrBlank()) return SYSTEM
            val normalized = raw.replace('_', '-')
            entries.firstOrNull { it.tag.isNotEmpty() && it.tag.equals(normalized, ignoreCase = true) }
                ?.let { return it }
            val primary = normalized.substringBefore('-').lowercase(Locale.ROOT)
            return entries.firstOrNull { it.tag.length == 2 && it.tag == primary } ?: SYSTEM
        }
    }
}

/**
 * Per-app language. Android 13+ (API 33) stores it in [LocaleManager]. Older versions keep the
 * tag in our own preferences and wrap the base context in [wrap] before the UI is created.
 */
object AppLocale {
    private const val PREFS = "expanda_ui"
    private const val KEY_LANGUAGE_TAG = "app_language_tag"

    fun current(context: Context): AppLanguage =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            if (locales.isEmpty) AppLanguage.SYSTEM else AppLanguage.fromLocaleTag(locales.get(0)?.toLanguageTag())
        } else {
            AppLanguage.fromStoredTag(prefs(context).getString(KEY_LANGUAGE_TAG, null))
        }

    /** Applies [language]. On API 26-32 the caller must recreate the activity to see the change. */
    fun apply(activity: Activity, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                if (language == AppLanguage.SYSTEM) LocaleList.getEmptyLocaleList()
                else LocaleList.forLanguageTags(language.tag)
        } else {
            prefs(activity).edit().putString(KEY_LANGUAGE_TAG, language.tag).commit()
            activity.recreate()
        }
    }

    /** Returns a context that uses the stored language on API 26-32; a no-op elsewhere. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val language = AppLanguage.fromStoredTag(prefs(base).getString(KEY_LANGUAGE_TAG, null))
        if (language == AppLanguage.SYSTEM) return base
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(language.tag))
        return base.createConfigurationContext(configuration)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
