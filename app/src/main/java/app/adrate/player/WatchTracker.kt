package app.adrate.player

/**
 * Counts the time an ad was actually playing (paused and buffering time excluded), as a client
 * check before asking the server to confirm the view (SPEC §7.2). [clock] is monotonic ms.
 */
class WatchTracker(private val clock: () -> Long) {
    private var playingSince: Long? = null
    private var accumulatedMs = 0L

    fun onPlayingChanged(isPlaying: Boolean) {
        val now = clock()
        val since = playingSince
        if (isPlaying && since == null) {
            playingSince = now
        } else if (!isPlaying && since != null) {
            accumulatedMs += (now - since).coerceAtLeast(0)
            playingSince = null
        }
    }

    fun watchedMs(): Long = accumulatedMs + (playingSince?.let { (clock() - it).coerceAtLeast(0) } ?: 0)

    /** Some slack for the player's own timing; the server applies the strict check. */
    fun watchedEnough(durationMs: Long, ratio: Double = REQUIRED_RATIO): Boolean =
        watchedMs() >= (durationMs * ratio).toLong()

    fun reset() {
        playingSince = null
        accumulatedMs = 0
    }

    companion object {
        const val REQUIRED_RATIO = 0.9
    }
}
