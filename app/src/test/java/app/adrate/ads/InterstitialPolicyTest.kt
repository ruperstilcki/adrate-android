package app.adrate.ads

import app.adrate.ads.InterstitialPolicy.Config
import app.adrate.ads.InterstitialPolicy.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterstitialPolicyTest {
    private val config = Config(enabled = true, everyN = 2, minIntervalMs = 90_000)
    private val now = 1_000_000L

    private fun show(state: State, c: Config = config, nowMs: Long = now, pauseEnds: Long? = null, consent: Boolean = true) =
        InterstitialPolicy.shouldShow(c, state, nowMs, pauseEnds, consent)

    @Test fun `no ad after the first rating`() {
        assertFalse(show(InterstitialPolicy.afterRating(State())))
    }

    @Test fun `ad after the second rating`() {
        val state = InterstitialPolicy.afterRating(InterstitialPolicy.afterRating(State()))
        assertEquals(2, state.ratingsSinceLastAd)
        assertTrue(show(state))
    }

    @Test fun `every N below 2 is treated as 2 (AdMob rule)`() {
        assertFalse(show(State(ratingsSinceLastAd = 1), config.copy(everyN = 1)))
        assertFalse(show(State(ratingsSinceLastAd = 1), config.copy(everyN = 0)))
        assertTrue(show(State(ratingsSinceLastAd = 2), config.copy(everyN = 1)))
    }

    @Test fun `larger N waits longer`() {
        val c = config.copy(everyN = 5)
        assertFalse(show(State(ratingsSinceLastAd = 4), c))
        assertTrue(show(State(ratingsSinceLastAd = 5), c))
    }

    @Test fun `switched off, no consent or paused means no ad`() {
        val ready = State(ratingsSinceLastAd = 3)
        assertFalse(show(ready, config.copy(enabled = false)))
        assertFalse(show(ready, consent = false))
        assertFalse(show(ready, pauseEnds = now + 1))
        assertTrue(show(ready, pauseEnds = now))
        assertTrue(show(ready, pauseEnds = now - 1))
    }

    @Test fun `minimum interval between ads`() {
        val shown = InterstitialPolicy.afterShown(now)
        assertEquals(0, shown.ratingsSinceLastAd)
        val ready = shown.copy(ratingsSinceLastAd = 2)
        assertFalse(show(ready, nowMs = now + 89_999))
        assertTrue(show(ready, nowMs = now + 90_000))
    }

    @Test fun `clock moved backwards does not block ads forever`() {
        val ready = State(ratingsSinceLastAd = 2, lastShownAtMs = now)
        assertTrue(show(ready, nowMs = now - 10_000))
    }
}
