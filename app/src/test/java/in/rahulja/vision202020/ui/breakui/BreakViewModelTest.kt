package `in`.rahulja.vision202020.ui.breakui

import `in`.rahulja.vision202020.domain.port.TimerCommands
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.STRICT_SAFE_PREFERENCES
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BreakViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repository: PreferencesRepository
    private lateinit var commands: TimerCommands
    private val store = TimerStateStoreImpl()

    private val restBreak = TimerStatus.RestBreak(remainingSeconds = 20, totalSeconds = 20, breakStartedTimestampMs = 1000L)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic(android.util.Log::class)
        every { android.util.Log.w(any(), any(), any()) } returns 0
        repository = mockk(relaxed = true)
        commands = mockk(relaxed = true)
        every { repository.preferencesFlow } returns flowOf(UserPreferences())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(android.util.Log::class)
    }

    private fun createViewModel() = BreakViewModel(repository, store, commands)

    @Test
    fun `preferences stay unloaded until the first emission`() = runTest(testDispatcher) {
        every { repository.preferencesFlow } returns flowOf(UserPreferences(workDurationMinutes = 15))
        val viewModel = createViewModel()
        assertNull(viewModel.preferences.value)
        assertEquals(15, viewModel.preferences.first { it != null }?.workDurationMinutes)
    }

    @Test
    fun `read failure falls back to strict-safe preferences, never non-strict`() = runTest(testDispatcher) {
        every { repository.preferencesFlow } returns flow<UserPreferences> { throw IOException("disk gone") }
        val viewModel = createViewModel()
        val loaded = viewModel.preferences.first { it != null }
        assertEquals(STRICT_SAFE_PREFERENCES, loaded)
        assertTrue(loaded!!.strictMode)
    }

    @Test
    fun `skip is ignored until preferences load`() = runTest(testDispatcher) {
        store.updateStatus(restBreak)
        val viewModel = createViewModel()

        viewModel.onSkip()

        verify(exactly = 0) { commands.completeBreak(any()) }
        assertFalse(viewModel.shouldFinish.value)

        val collectJob = backgroundScope.launch { viewModel.preferences.collect { } }
        try {
            viewModel.onSkip()
            verify { commands.completeBreak(fromBreakUi = true) }
            assertTrue(viewModel.shouldFinish.value)
        } finally {
            collectJob.cancel()
        }
    }

    @Test
    fun `snooze dispatches and finishes`() = runTest(testDispatcher) {
        store.updateStatus(restBreak)
        val viewModel = createViewModel()

        viewModel.onSnooze()

        verify { commands.snooze() }
        assertTrue(viewModel.shouldFinish.value)
    }

    @Test
    fun `cold start without a break finishes after the timeout`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        testScheduler.advanceTimeBy(1_999)
        assertFalse(viewModel.shouldFinish.value)
        testScheduler.advanceTimeBy(1)
        testScheduler.runCurrent()
        assertTrue(viewModel.shouldFinish.value)
    }

    @Test
    fun `observed break keeps screen open until it leaves`() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        store.updateStatus(restBreak)
        testScheduler.advanceTimeBy(3_000)
        assertFalse(viewModel.shouldFinish.value)

        store.updateStatus(TimerStatus.Snoozed(remainingSeconds = 60, totalSeconds = 300, deadlineTimestampMs = 2000L))
        testScheduler.runCurrent()
        assertTrue(viewModel.shouldFinish.value)
    }

    @Test
    fun `initial break stays open until it completes`() = runTest(testDispatcher) {
        store.updateStatus(restBreak)
        val viewModel = createViewModel()

        testScheduler.advanceTimeBy(3_000)
        assertFalse(viewModel.shouldFinish.value)

        store.updateStatus(TimerStatus.Idle)
        testScheduler.runCurrent()
        assertTrue(viewModel.shouldFinish.value)
    }
}
