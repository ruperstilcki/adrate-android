package app.adrate.util

/**
 * Levels from lifetime earned points (SPEC §9.4): motivation before any money flows.
 * Lifetime points only grow, so spending points on an ad pause never lowers the level.
 */
object Levels {
    /** Points needed to reach level i + 1 (level 1 starts at 0). */
    val thresholds: List<Long> = listOf(0, 100, 300, 700, 1_500, 3_000, 6_000, 12_000, 25_000, 50_000)

    data class Level(val number: Int, val currentFloor: Long, val nextThreshold: Long?) {
        val isMax: Boolean get() = nextThreshold == null

        /** Progress towards the next level, 0..1 (1 at the top level). */
        fun progress(points: Long): Float {
            val next = nextThreshold ?: return 1f
            val span = (next - currentFloor).coerceAtLeast(1)
            return ((points - currentFloor).toFloat() / span).coerceIn(0f, 1f)
        }
    }

    fun forPoints(lifetimePoints: Long): Level {
        val points = lifetimePoints.coerceAtLeast(0)
        val index = thresholds.indexOfLast { points >= it }
        return Level(
            number = index + 1,
            currentFloor = thresholds[index],
            nextThreshold = thresholds.getOrNull(index + 1),
        )
    }
}
