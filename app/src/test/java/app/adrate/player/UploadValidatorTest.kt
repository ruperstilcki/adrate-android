package app.adrate.player

import app.adrate.player.UploadValidator.Problem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadValidatorTest {
    private val mb = 1024L * 1024

    @Test fun `a normal 30 second mp4 is fine`() {
        val r = UploadValidator.check("video/mp4", hasVideo = true, durationMs = 30_000, sizeBytes = 8 * mb)
        assertTrue(r.ok)
        assertFalse(r.largeFileWarning)
    }

    @Test fun `limits are inclusive`() {
        assertTrue(UploadValidator.check("video/mp4", true, 5_000, 50 * mb).ok)
        assertTrue(UploadValidator.check("video/mp4", true, 120_000, 1).ok)
    }

    @Test fun `every problem is reported`() {
        val r = UploadValidator.check("video/quicktime", hasVideo = false, durationMs = 4_999, sizeBytes = 50 * mb + 1)
        assertEquals(listOf(Problem.NOT_MP4, Problem.NO_VIDEO, Problem.TOO_SHORT, Problem.TOO_BIG), r.problems)
        assertEquals(listOf(Problem.TOO_LONG), UploadValidator.check("video/mp4", true, 120_001, mb).problems)
    }

    @Test fun `unknown mime type is not rejected`() {
        assertTrue(UploadValidator.check(null, true, 30_000, mb).ok)
    }

    @Test fun `large but allowed file gets a warning`() {
        val r = UploadValidator.check("video/mp4", true, 30_000, 21 * mb)
        assertTrue(r.ok)
        assertTrue(r.largeFileWarning)
        assertFalse(UploadValidator.check("video/mp4", true, 30_000, 51 * mb).largeFileWarning)
    }
}
