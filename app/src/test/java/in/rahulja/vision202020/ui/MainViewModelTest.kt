package `in`.rahulja.vision202020.ui

import android.util.Log
import `in`.rahulja.vision202020.domain.settings.AppThemeMode
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.VibrationIntensity
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.ui.main.MainViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var mockRepository: PreferencesRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        mockRepository = mockk(relaxed = true)
        every { mockRepository.preferencesFlow } returns flowOf(
            UserPreferences(
                workDurationMinutes = 20,
                restDurationSeconds = 20,
                naturalBreakMinutes = 5,
                enforcementMode = EnforcementMode.BLOCKER_OVERLAY
            )
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialPreferencesLoaded() = runTest(testDispatcher) {
        val viewModel = MainViewModel(mockRepository, TimerStateStoreImpl())

        val loadedPrefs = viewModel.userPreferences.first()
        assertEquals(20, loadedPrefs.workDurationMinutes)
        assertEquals(EnforcementMode.BLOCKER_OVERLAY, loadedPrefs.enforcementMode)
    }

    @Test
    fun testUpdateEnforcementModeDispatchesToRepo() = runTest(testDispatcher) {
        val viewModel = MainViewModel(mockRepository, TimerStateStoreImpl())
        viewModel.setEnforcementMode(EnforcementMode.NOTIFICATION_ONLY)

        coVerify { mockRepository.updateEnforcementMode(EnforcementMode.NOTIFICATION_ONLY) }
    }

    @Test
    fun testUpdateVibrationIntensityDispatchesToRepo() = runTest(testDispatcher) {
        val viewModel = MainViewModel(mockRepository, TimerStateStoreImpl())
        viewModel.setVibrationIntensity(VibrationIntensity.HIGH)

        coVerify { mockRepository.updateVibrationIntensity(VibrationIntensity.HIGH) }
    }

    @Test
    fun preferenceReadFailureKeepsStrictAndEmitsErrorEvent() = runTest(testDispatcher) {
        mockkStatic(Log::class)
        every { Log.w(any(), any(), any()) } returns 0
        every { mockRepository.preferencesFlow } returns flow { throw IOException("corrupt") }
        val viewModel = MainViewModel(mockRepository, TimerStateStoreImpl())
        val event = backgroundScope.async { viewModel.preferencesErrorEvents.first() }
        val collectJob = backgroundScope.launch { viewModel.userPreferences.collect { } }
        try {
            assertTrue(viewModel.userPreferences.value.strictMode)
            event.await()
        } finally {
            collectJob.cancel()
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun midStreamFailureAfterNonStrictEmissionForcesStrictOnLastKnown() = runTest(testDispatcher) {
        mockkStatic(Log::class)
        every { Log.w(any(), any(), any()) } returns 0
        every { mockRepository.preferencesFlow } returns flow {
            emit(UserPreferences(workDurationMinutes = 25, strictMode = false))
            throw IllegalStateException("corrupt type")
        }
        val viewModel = MainViewModel(mockRepository, TimerStateStoreImpl())
        val event = backgroundScope.async { viewModel.preferencesErrorEvents.first() }
        val collectJob = backgroundScope.launch { viewModel.userPreferences.collect { } }
        try {
            event.await()
            assertTrue("mid-stream failure must force strict on last-known", viewModel.userPreferences.value.strictMode)
            assertEquals("last-known values other than strictMode are retained", 25, viewModel.userPreferences.value.workDurationMinutes)
        } finally {
            collectJob.cancel()
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun preferenceWriteFailureEmitsEventPerFailureAndDoesNotEscape() = runTest(testDispatcher) {
        mockkStatic(Log::class)
        every { Log.w(any(), any(), any()) } returns 0
        try {
            val viewModel = MainViewModel(mockRepository, TimerStateStoreImpl())
            val events = mutableListOf<Unit>()
            val collectJob = backgroundScope.launch { viewModel.preferencesErrorEvents.collect { events.add(Unit) } }
            try {
                coEvery { mockRepository.updateStrictMode(true) } coAnswers {
                    throw IOException("disk full")
                }
                viewModel.setStrictMode(true)
                assertEquals(1, events.size)

                coEvery { mockRepository.updateStrictMode(true) } returns Unit
                viewModel.setStrictMode(true)
                assertEquals("a successful write must not emit", 1, events.size)

                coEvery { mockRepository.updateStrictMode(true) } coAnswers {
                    throw IllegalStateException("corrupt type")
                }
                viewModel.setStrictMode(true)
                assertEquals("a second failure must not be swallowed", 2, events.size)
            } finally {
                collectJob.cancel()
            }
        } finally {
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun testUpdateAppThemeDispatchesToRepo() = runTest(testDispatcher) {
        val viewModel = MainViewModel(mockRepository, TimerStateStoreImpl())
        viewModel.setAppTheme(AppThemeMode.OLED_BLACK)

        coVerify { mockRepository.updateAppTheme(AppThemeMode.OLED_BLACK) }
    }
}
