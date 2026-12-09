package com.chatua.app.data

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/**
 * Язык приложения: украинский или английский.
 * По умолчанию берётся английский, если язык системы английский, иначе украинский.
 */
object Locales {
    const val UK = "uk"
    const val EN = "en"
    private const val PREFS = "chatua_prefs"
    private const val KEY_LANGUAGE = "language"

    /** Выбранный язык; без явного выбора — по языку системы. */
    fun code(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, null)
        if (saved == UK || saved == EN) return saved
        val system = Resources.getSystem().configuration.locales[0].language
        return if (system == EN) EN else UK
    }

    fun save(context: Context, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LANGUAGE, code).apply()
    }

    /** Контекст с выбранным языком — для Activity и для строк вне Compose (уведомления, ошибки). */
    fun wrap(base: Context): Context {
        val locale = Locale(code(base))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
