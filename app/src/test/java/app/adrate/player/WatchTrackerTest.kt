package app.adrate.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTrackerTest {
    private var now = 0L
    private val tracker = WatchTracker { now }

    @Test fun `counts only playing time`() {
        tracker.onPlayingChanged(true)
        now = 10_000
        tracker.onPlayingChanged(false) // paused
        now = 60_000
        tracker.onPlayingChanged(true)
        now = 65_000
        assertEquals(15_000, tracker.watchedMs())
    }

    @Test fun `repeated events do not double count`() {
        tracker.onPlayingChanged(true)
        now = 5_000
        tracker.onPlayingChanged(true)
        now = 10_000
        tracker.onPlayingChanged(false)
        tracker.onPlayingChanged(false)
        assertEquals(10_000, tracker.watchedMs())
    }

    @Test fun `needs 90 percent of the duration`() {
        tracker.onPlayingChanged(true)
        now = 26_999
        assertFalse(tracker.watchedEnough(30_000))
        now = 27_000
        assertTrue(tracker.watchedEnough(30_000))
    }

    @Test fun `reset starts from zero`() {
        tracker.onPlayingChanged(true)
        now = 20_000
        tracker.reset()
        assertEquals(0, tracker.watchedMs())
    }
}
