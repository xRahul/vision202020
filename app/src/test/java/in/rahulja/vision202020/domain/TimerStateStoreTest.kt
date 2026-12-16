package `in`.rahulja.vision202020.domain
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerStateStoreTest {

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state is Idle`() = runTest {
        val store = TimerStateStoreImpl()
        assertEquals(TimerStatus.Idle, store.state.value)
    }

    @Test
    fun `state transitions update shared flow`() = runTest {
        val store = TimerStateStoreImpl()
        val job = launch { store.state.collect { it } }
        store.updateStatus(
            TimerStatus.Working(remainingSeconds = 1200, elapsedSeconds = 0, totalSeconds = 1200)
        )
        assertEquals(
            TimerStatus.Working(remainingSeconds = 1200, elapsedSeconds = 0, totalSeconds = 1200),
            store.state.value
        )
        job.cancel()
    }

    @Test
    fun `state transitions to RestBreak`() = runTest {
        val store = TimerStateStoreImpl()
        store.updateStatus(TimerStatus.RestBreak(remainingSeconds = 20, totalSeconds = 20, breakStartedTimestampMs = 0L))
        assertEquals(
            TimerStatus.RestBreak(remainingSeconds = 20, totalSeconds = 20, breakStartedTimestampMs = 0L),
            store.state.value
        )
    }

    @Test
    fun `state transitions to Snoozed`() = runTest {
        val store = TimerStateStoreImpl()
        store.updateStatus(TimerStatus.Snoozed(remainingSeconds = 60, totalSeconds = 60))
        assertEquals(TimerStatus.Snoozed(remainingSeconds = 60, totalSeconds = 60), store.state.value)
    }

    @Test
    fun `state transitions back to Idle`() = runTest {
        val store = TimerStateStoreImpl()
        store.updateStatus(TimerStatus.Idle)
        assertEquals(TimerStatus.Idle, store.state.value)
    }

    @Test
    fun `state retains latest value`() = runTest {
        val store = TimerStateStoreImpl()
        val expected = TimerStatus.Working(remainingSeconds = 600, elapsedSeconds = 600, totalSeconds = 1200)
        store.updateStatus(expected)
        assertTrue(store.state.value is TimerStatus.Working)
        assertEquals(expected, store.state.value)
    }
}
