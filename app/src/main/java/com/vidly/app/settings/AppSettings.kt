package com.vidly.app.settings

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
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
    const val LANGUAGE_SYSTEM = "system"
    const val LANGUAGE_INDONESIAN = "id"
    const val LANGUAGE_ENGLISH = "en"

    fun themeMode(context: Context): ThemeMode = ThemeMode.fromPreference(
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(KEY_THEME, ThemeMode.SYSTEM.preferenceValue)
    )

    /**
     * Single source of truth for the app language: the per-app locale applied
     * through [AppCompatDelegate], so the choice also follows the app across
     * process restarts and Android's per-app language settings.
     */
    fun language(): String {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (tags.isBlank()) return LANGUAGE_SYSTEM
        val primary = tags.substringBefore('-').substringBefore(',').lowercase(Locale.ROOT)
        return when (primary) {
            "id", "in" -> LANGUAGE_INDONESIAN
            "en" -> LANGUAGE_ENGLISH
            else -> primary
        }
    }

    fun setLanguage(languageCode: String) {
        val locales = if (languageCode == LANGUAGE_SYSTEM || languageCode.isBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(languageCode)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun getLocaleForLanguage(languageCode: String, systemLocale: Locale = Locale.getDefault()): Locale = when (languageCode) {
        LANGUAGE_INDONESIAN -> Locale.forLanguageTag("id-ID")
        LANGUAGE_ENGLISH -> Locale.forLanguageTag("en-US")
        else -> systemLocale
    }
}

object AppLocale {
    /** Wraps [context] with the chosen app locale for notifications and background work. */
    fun wrap(context: Context, languageCode: String): Context {
        val systemLocale = context.resources.configuration.locales[0]
        val locale = AppSettings.getLocaleForLanguage(languageCode, systemLocale)
        Locale.setDefault(locale)

        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
            setLocales(LocaleList(locale))
        }
        return context.createConfigurationContext(configuration)
    }
}
