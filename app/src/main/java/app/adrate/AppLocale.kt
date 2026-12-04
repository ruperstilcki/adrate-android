package app.adrate

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import app.adrate.data.Settings
import java.util.Locale

/**
 * App language: English or Serbian Latin (`sr-Latn`), or the system's (SPEC §12). Android 13+
 * keeps it as the per-app language; older versions get it by wrapping the activity's context.
 */
object AppLocale {
    const val SYSTEM = ""
    val choices = listOf(SYSTEM, "en", "sr-Latn")

    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val tag = Settings.language(base).ifEmpty { return base }
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return base.createConfigurationContext(config)
    }

    fun current(context: Context): String =
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
                .let { tags -> choices.firstOrNull { it.isNotEmpty() && tags.equals(it, ignoreCase = true) } ?: tags }
        } else {
            Settings.language(context)
        }

    fun set(activity: Activity, settings: Settings, tag: String) {
        settings.language = tag
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            activity.recreate()
        }
    }

    /**
     * First run on a phone set to Serbian (often Cyrillic `sr`, which has no resources here and
     * would fall back to English): pick Serbian Latin once. The user can change it in Settings.
     */
    fun applyFirstRunDefault(context: Context, settings: Settings) {
        if (settings.languageChosen) return
        val system = Locale.getDefault()
        if (system.language == "sr" || system.language == "hr" || system.language == "bs" || system.language == "sh") {
            settings.language = "sr-Latn"
            if (Build.VERSION.SDK_INT >= 33) {
                context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags("sr-Latn")
            }
        } else {
            settings.language = SYSTEM
        }
    }
}
