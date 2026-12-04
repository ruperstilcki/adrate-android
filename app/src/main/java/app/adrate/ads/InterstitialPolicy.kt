package app.adrate.ads

/**
 * When an interstitial may follow a rating (SPEC §10.2). AdMob allows at most one interstitial
 * per two user actions and never one right after another, so `everyN` is at least 2 and there is
 * a minimum interval between ads.
 */
object InterstitialPolicy {
    const val MIN_EVERY_N = 2

    data class Config(val enabled: Boolean, val everyN: Int, val minIntervalMs: Long)

    data class State(val ratingsSinceLastAd: Int = 0, val lastShownAtMs: Long? = null)

    fun afterRating(state: State): State = state.copy(ratingsSinceLastAd = state.ratingsSinceLastAd + 1)

    fun afterShown(nowMs: Long): State = State(ratingsSinceLastAd = 0, lastShownAtMs = nowMs)

    fun shouldShow(config: Config, state: State, nowMs: Long, pauseEndsAtMs: Long?, canRequestAds: Boolean): Boolean {
        if (!config.enabled || !canRequestAds) return false
        if (pauseEndsAtMs != null && nowMs < pauseEndsAtMs) return false
        if (state.ratingsSinceLastAd < maxOf(MIN_EVERY_N, config.everyN)) return false
        val last = state.lastShownAtMs ?: return true
        // A clock that moved backwards must not switch ads off for good.
        return nowMs < last || nowMs - last >= config.minIntervalMs
    }
}
