package app.adrate.ui.common

import androidx.annotation.StringRes
import app.adrate.R

/** Localized names for the fixed server-side lists (Catalog). */
object Labels {
    @StringRes
    fun category(key: String): Int = when (key) {
        "food" -> R.string.category_food
        "drinks" -> R.string.category_drinks
        "tech" -> R.string.category_tech
        "fashion" -> R.string.category_fashion
        "beauty" -> R.string.category_beauty
        "auto" -> R.string.category_auto
        "finance" -> R.string.category_finance
        "telecom" -> R.string.category_telecom
        "retail" -> R.string.category_retail
        "travel" -> R.string.category_travel
        "entertainment" -> R.string.category_entertainment
        else -> R.string.category_other
    }

    @StringRes
    fun tag(key: String): Int = when (key) {
        "funny" -> R.string.tag_funny
        "informative" -> R.string.tag_informative
        "creative" -> R.string.tag_creative
        "memorable" -> R.string.tag_memorable
        "annoying" -> R.string.tag_annoying
        "too_long" -> R.string.tag_too_long
        "boring" -> R.string.tag_boring
        else -> R.string.tag_confusing
    }

    @StringRes
    fun reportReason(key: String): Int = when (key) {
        "spam" -> R.string.report_spam
        "abuse" -> R.string.report_abuse
        "hate" -> R.string.report_hate
        "sexual" -> R.string.report_sexual
        else -> R.string.report_other
    }

    @StringRes
    fun gender(key: String): Int = when (key) {
        "female" -> R.string.gender_female
        "male" -> R.string.gender_male
        "other" -> R.string.gender_other
        else -> R.string.gender_unknown
    }

    @StringRes
    fun ledgerReason(key: String): Int = when (key) {
        "rating" -> R.string.ledger_rating
        "ad_pause" -> R.string.ledger_ad_pause
        "admin_adjust" -> R.string.ledger_admin_adjust
        else -> R.string.ledger_payout
    }
}
