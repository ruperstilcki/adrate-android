package app.adrate.data

import app.adrate.R
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RpcErrorTest {
    @Test fun `server codes map to their messages`() {
        assertEquals(R.string.error_already_rated, RpcError.messageRes("already_rated"))
        assertEquals(R.string.error_not_watched, RpcError.messageRes("not_watched"))
        assertEquals(R.string.error_view_expired, RpcError.messageRes("view_abandoned"))
        assertEquals(R.string.error_insufficient_points, RpcError.messageRes("insufficient_points"))
        assertEquals(R.string.error_terms_required, RpcError.messageRes("terms_outdated"))
    }

    @Test fun `unknown codes fall back to the generic message`() {
        assertEquals(R.string.error_generic, RpcError.messageRes("something_new"))
        assertEquals(R.string.error_generic, RpcError.messageRes(IllegalStateException("x")))
    }

    @Test fun `io errors are network errors`() {
        assertEquals("network", RpcError.code(IOException("offline")))
        assertEquals(R.string.error_network, RpcError.messageRes(IOException()))
    }

    @Test fun `attempt captures failures but not cancellation`() {
        assertTrue(attempt { error("boom") }.isFailure)
        assertEquals(3, attempt { 1 + 2 }.getOrThrow())
        var rethrown = false
        try {
            attempt { throw CancellationException("cancelled") }
        } catch (e: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
    }
}
