package app.adrate.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelsTest {
    @Test fun `level boundaries`() {
        assertEquals(1, Levels.forPoints(0).number)
        assertEquals(1, Levels.forPoints(99).number)
        assertEquals(2, Levels.forPoints(100).number)
        assertEquals(3, Levels.forPoints(300).number)
        assertEquals(10, Levels.forPoints(50_000).number)
        assertEquals(10, Levels.forPoints(10_000_000).number)
    }

    @Test fun `negative points are level 1`() {
        assertEquals(1, Levels.forPoints(-5).number)
    }

    @Test fun `progress inside a level`() {
        val l = Levels.forPoints(200)
        assertEquals(100L, l.currentFloor)
        assertEquals(300L, l.nextThreshold)
        assertEquals(0.5f, l.progress(200), 1e-6f)
    }

    @Test fun `top level is full`() {
        val l = Levels.forPoints(60_000)
        assertTrue(l.isMax)
        assertNull(l.nextThreshold)
        assertEquals(1f, l.progress(60_000), 0f)
    }

    @Test fun `thresholds grow`() {
        assertTrue(Levels.thresholds.zipWithNext().all { (a, b) -> b > a })
    }
}
