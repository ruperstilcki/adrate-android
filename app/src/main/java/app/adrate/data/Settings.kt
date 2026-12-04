package app.adrate.data

import android.content.Context
import androidx.core.content.edit
import app.adrate.ads.InterstitialPolicy

/** Small per-device settings (SharedPreferences, excluded from backups). */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** App language as a BCP 47 tag (`en`, `sr-Latn`), or empty for the system language. */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "").orEmpty()
        set(value) = prefs.edit(commit = true) { putString(KEY_LANGUAGE, value).putBoolean(KEY_LANGUAGE_CHOSEN, true) }

    /** False until the language was chosen once (by the user or the first-run default). */
    val languageChosen: Boolean get() = prefs.getBoolean(KEY_LANGUAGE_CHOSEN, false)

    var muted: Boolean
        get() = prefs.getBoolean(KEY_MUTED, false)
        set(value) = prefs.edit { putBoolean(KEY_MUTED, value) }

    /** Counter state for interstitials after ratings (SPEC §10.2), kept across app restarts. */
    var interstitialState: InterstitialPolicy.State
        get() = InterstitialPolicy.State(
            ratingsSinceLastAd = prefs.getInt(KEY_RATINGS_SINCE_AD, 0),
            lastShownAtMs = prefs.getLong(KEY_LAST_AD_AT, -1L).takeIf { it >= 0 },
        )
        set(value) = prefs.edit {
            putInt(KEY_RATINGS_SINCE_AD, value.ratingsSinceLastAd)
            putLong(KEY_LAST_AD_AT, value.lastShownAtMs ?: -1L)
        }

    companion object {
        private const val FILE = "settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_LANGUAGE_CHOSEN = "languageChosen"
        private const val KEY_MUTED = "muted"
        private const val KEY_RATINGS_SINCE_AD = "ratingsSinceAd"
        private const val KEY_LAST_AD_AT = "lastAdAt"

        /** Reads only the language, before the app is set up (from attachBaseContext). */
        fun language(context: Context): String =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, "").orEmpty()
    }
}
