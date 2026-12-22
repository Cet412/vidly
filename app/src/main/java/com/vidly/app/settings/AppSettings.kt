package com.vidly.app.settings

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class ThemeMode(val preferenceValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromPreference(value: String?): ThemeMode = entries.firstOrNull {
            it.preferenceValue == value
        } ?: SYSTEM
    }
}

object AppSettings {
    const val PREFERENCES = "vidly_app_settings"
    const val KEY_THEME = "theme_mode"
    const val KEY_LANGUAGE = "language_code"
    const val LANGUAGE_SYSTEM = "system"
    const val LANGUAGE_INDONESIAN = "id"
    const val LANGUAGE_ENGLISH = "en"

    fun themeMode(context: Context): ThemeMode = ThemeMode.fromPreference(
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(KEY_THEME, ThemeMode.SYSTEM.preferenceValue)
    )

    fun language(context: Context): String = context
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        .getString(KEY_LANGUAGE, LANGUAGE_SYSTEM)
        ?: LANGUAGE_SYSTEM

    fun getLocaleForLanguage(languageCode: String, systemLocale: Locale = Locale.getDefault()): Locale = when (languageCode) {
        LANGUAGE_INDONESIAN -> Locale.forLanguageTag("id-ID")
        LANGUAGE_ENGLISH -> Locale.forLanguageTag("en-US")
        else -> systemLocale
    }
}

object AppLocale {
    /** Wraps [context] so both Android resources and Compose strings use the chosen language. */
    fun wrap(context: Context, languageCode: String): Context {
        val systemLocale = context.resources.configuration.locales[0]
        val locale = AppSettings.getLocaleForLanguage(languageCode, systemLocale)
        Locale.setDefault(locale)

        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                setLocales(LocaleList(locale))
            }
        }
        return context.createConfigurationContext(configuration)
    }
}
