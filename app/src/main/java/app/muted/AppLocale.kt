package app.muted

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * App language override.
 *
 * Android 13+ uses the platform per-app language, so the choice also shows up in
 * the system settings. Older versions store the tag and wrap the Activity context
 * with a localized configuration.
 */
object AppLocale {
    const val SYSTEM = ""
    const val ENGLISH = "en"
    const val SPANISH = "es"

    private const val PREFS = "muted"
    private const val KEY = "language"

    fun currentTag(context: Context): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)
                .applicationLocales
                .toLanguageTags()
        } else {
            prefs(context).getString(KEY, SYSTEM) ?: SYSTEM
        }
    }

    fun set(context: Context, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = if (tag.isEmpty()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(tag)
            }
            context.getSystemService(LocaleManager::class.java).applicationLocales = locales
        } else {
            prefs(context).edit().putString(KEY, tag).apply()
        }
        (context as? Activity)?.recreate()
    }

    /** Apply the stored language below Android 13; newer versions localize the app themselves. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = prefs(base).getString(KEY, SYSTEM) ?: SYSTEM
        if (tag.isEmpty()) return base

        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
