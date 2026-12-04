package app.adrate.ads

import kotlin.math.ceil

/**
 * Recommended price of an ad pause in points (SPEC §9.2): the points a user pays must be worth at
 * least [Inputs.margin] times the ad revenue the pause costs, so a pause never puts the owner in
 * the negative. The admin sets the real price; this only advises.
 */
object PausePricing {

    data class Inputs(
        val hours: Int,
        /** Ratings per hour of a heavy user (who buys pauses), not the average. */
        val ratingsPerHour: Double,
        /** The daily cap of rewarded ratings also caps how many ads a pause can skip. */
        val maxRatingsPerDay: Int,
        val everyN: Int,
        val ecpmUsd: Double,
        /** Nominal value of one point. */
        val pointValueUsd: Double,
        val margin: Double = 2.0,
    )

    /** Interstitials the user would have seen during the pause. */
    fun expectedSkippedAds(i: Inputs): Double {
        val ratings = minOf(i.ratingsPerHour * i.hours, i.maxRatingsPerDay * ceil(i.hours / 24.0))
        return ratings / maxOf(InterstitialPolicy.MIN_EVERY_N, i.everyN)
    }

    fun forgoneRevenueUsd(i: Inputs): Double = expectedSkippedAds(i) * i.ecpmUsd / 1000.0

    fun minimumPricePoints(i: Inputs): Long {
        require(i.hours > 0) { "hours must be positive" }
        require(i.pointValueUsd > 0) { "point value must be positive" }
        require(i.margin >= 1.0) { "margin must be at least 1" }
        require(i.ratingsPerHour >= 0 && i.ecpmUsd >= 0 && i.maxRatingsPerDay >= 0) { "inputs must not be negative" }
        val points = i.margin * forgoneRevenueUsd(i) / i.pointValueUsd
        // Round up; tiny epsilon so 60.000000001 from floating point is still 60.
        return ceil(points - 1e-9).toLong().coerceAtLeast(1)
    }
}
