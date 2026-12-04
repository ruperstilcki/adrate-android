package app.adrate.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PausePricingTest {
    private val base = PausePricing.Inputs(
        hours = 1,
        ratingsPerHour = 20.0,
        maxRatingsPerDay = 1000,
        everyN = 2,
        ecpmUsd = 3.0,
        pointValueUsd = 0.001,
        margin = 2.0,
    )

    @Test fun `SPEC example - one hour costs 60 points`() {
        // 20 ratings / 2 = 10 skipped ads; 10 * $3 / 1000 = $0.03; x2 margin = $0.06 = 60 points.
        assertEquals(10.0, PausePricing.expectedSkippedAds(base), 1e-9)
        assertEquals(0.03, PausePricing.forgoneRevenueUsd(base), 1e-9)
        assertEquals(60L, PausePricing.minimumPricePoints(base))
    }

    @Test fun `daily cap limits the skipped ads of a long pause`() {
        val day = base.copy(hours = 24, maxRatingsPerDay = 30)
        // min(20 * 24, 30) = 30 ratings -> 15 ads -> $0.045 -> x2 = 90 points.
        assertEquals(15.0, PausePricing.expectedSkippedAds(day), 1e-9)
        assertEquals(90L, PausePricing.minimumPricePoints(day))
        // Two days allow two caps.
        assertEquals(30.0, PausePricing.expectedSkippedAds(day.copy(hours = 48)), 1e-9)
    }

    @Test fun `N below 2 is counted as 2`() {
        assertEquals(
            PausePricing.minimumPricePoints(base),
            PausePricing.minimumPricePoints(base.copy(everyN = 1)),
        )
    }

    @Test fun `price rounds up and is never zero`() {
        assertEquals(61L, PausePricing.minimumPricePoints(base.copy(ecpmUsd = 3.01)))
        assertEquals(1L, PausePricing.minimumPricePoints(base.copy(ecpmUsd = 0.0)))
    }

    @Test fun `pause never costs the owner money`() {
        for (hours in listOf(1, 6, 24, 48)) {
            for (ecpm in listOf(0.5, 2.0, 7.5)) {
                val i = base.copy(hours = hours, ecpmUsd = ecpm, maxRatingsPerDay = 30)
                val price = PausePricing.minimumPricePoints(i)
                assertTrue(price * i.pointValueUsd >= PausePricing.forgoneRevenueUsd(i))
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `margin below 1 is rejected`() {
        PausePricing.minimumPricePoints(base.copy(margin = 0.5))
    }
}
