package `in`.rahulja.vision202020.domain.settings

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictSafePreferencesTest {

    @Test
    fun `read failure emits strict defaults once, observes the error, then completes`() = runTest {
        var observed: Throwable? = null
        val failing = flow<UserPreferences> { throw IOException("disk gone") }
        val result = failing.strictSafeOnError(onError = { observed = it }).toList()
        assertEquals(listOf(STRICT_SAFE_PREFERENCES), result)
        assertTrue(observed is IOException)
    }

    @Test
    fun `custom fallback retains last-known values but forced strict`() = runTest {
        val lastKnown = UserPreferences(workDurationMinutes = 25, strictMode = false)
        val failing = flow<UserPreferences> { throw IOException("disk gone") }
        val result = failing.strictSafeOnError(fallback = { lastKnown.strictSafeCopy() }).first()
        assertEquals(25, result.workDurationMinutes)
        assertEquals(true, result.strictMode)
    }

    @Test
    fun `values before a failure are kept and cancellation still propagates`() = runTest {
        val mixed = flow<UserPreferences> {
            emit(UserPreferences(workDurationMinutes = 15))
            throw IOException("mid-stream")
        }
        val result = mixed.strictSafeOnError().toList()
        assertEquals(15, result[0].workDurationMinutes)
        assertEquals(STRICT_SAFE_PREFERENCES, result[1])

        val cancelling = flow<UserPreferences> { throw CancellationException("stop") }
        var cancelled = false
        try {
            cancelling.strictSafeOnError().toList()
        } catch (e: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }
}
