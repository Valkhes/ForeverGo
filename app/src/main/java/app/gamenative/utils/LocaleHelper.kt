package app.gamenative.utils

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Helper class for managing app locale/language settings.
 */
object LocaleHelper {

    /**
     * Supported languages in the app.
     * Key is the language code, value is the display name.
     * Only includes languages that have actual string resource files.
     */
    val SUPPORTED_LANGUAGES = linkedMapOf(
        "" to "System Default",
        "da" to "Dansk",
        "de" to "Deutsch",
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "it" to "Italiano",
        "ja" to "日本語",
        "ko" to "한국어",
        "pl" to "Polski",
        "pt-BR" to "Português (Brasil)",
        "ro" to "Română",
        "ru" to "Русский",
        "uk" to "Українська",
        "zh-CN" to "简体中文",
        "zh-TW" to "繁體中文",
    )

    /** Returns [languageCode] if supported, otherwise empty string (system default). */
    fun normalizeLanguageCode(languageCode: String): String =
        if (languageCode in SUPPORTED_LANGUAGES) languageCode else ""

    /**
     * Apply the saved language preference to the context.
     * @param context The context to update
     * @param languageCode The language code to apply (empty string for system default)
     * @return Updated context with the new locale
     */
    fun applyLanguage(context: Context, languageCode: String): Context {
        val normalized = normalizeLanguageCode(languageCode)
        if (normalized.isEmpty()) {
            // Restore the system default locale so switching back from an override takes effect.
            Locale.setDefault(systemDefaultLocale(context))
            return context
        }

        val locale = getLocaleFromCode(normalized)
        Locale.setDefault(locale)

        val config = Configuration(context.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(locale))
        } else {
            config.setLocale(locale)
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.createConfigurationContext(config)
        } else {
            @Suppress("DEPRECATION")
            context.resources.updateConfiguration(config, context.resources.displayMetrics)
            context
        }
    }

    private fun systemDefaultLocale(context: Context): Locale {
        return firstLocale(runCatching { Resources.getSystem()?.configuration }.getOrNull())
            ?: firstLocale(context.resources.configuration)
            ?: Locale.getDefault()
    }

    private fun firstLocale(config: Configuration?): Locale? {
        if (config == null) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (!config.locales.isEmpty) config.locales[0] else null
        } else {
            @Suppress("DEPRECATION")
            config.locale
        }
    }

    /**
     * Convert a language code string to a Locale object.
     * Handles language codes with region (e.g., "pt-BR", "zh-CN").
     */
    internal fun getLocaleFromCode(languageCode: String): Locale {
        return when {
            languageCode.contains("-") -> {
                val parts = languageCode.split("-")
                if (parts.size == 2) {
                    Locale(parts[0], parts[1])
                } else {
                    Locale(parts[0])
                }
            }
            else -> Locale(languageCode)
        }
    }

    /**
     * Get the display name for a language code.
     * @param languageCode The language code
     * @return The display name, or the code itself if not found
     */
    fun getLanguageDisplayName(languageCode: String): String {
        return SUPPORTED_LANGUAGES[languageCode] ?: languageCode
    }

    /**
     * Get the list of supported language codes.
     */
    fun getSupportedLanguageCodes(): List<String> {
        return SUPPORTED_LANGUAGES.keys.toList()
    }

    /**
     * Get the list of supported language display names.
     */
    fun getSupportedLanguageNames(): List<String> {
        return SUPPORTED_LANGUAGES.values.toList()
    }
}
