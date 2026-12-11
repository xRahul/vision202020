package `in`.rahulja.vision202020.ui

import android.util.Log
import `in`.rahulja.vision202020.data.AppThemeMode
import `in`.rahulja.vision202020.data.EnforcementMode
import `in`.rahulja.vision202020.data.PreferencesRepository
import `in`.rahulja.vision202020.data.UserPreferences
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
        val viewModel = MainViewModel(mockRepository)

        val loadedPrefs = viewModel.userPreferences.first()
        assertEquals(20, loadedPrefs.workDurationMinutes)
        assertEquals(EnforcementMode.BLOCKER_OVERLAY, loadedPrefs.enforcementMode)
    }

    @Test
    fun testUpdateEnforcementModeDispatchesToRepo() = runTest(testDispatcher) {
        val viewModel = MainViewModel(mockRepository)
        viewModel.setEnforcementMode(EnforcementMode.NOTIFICATION_ONLY)

        coVerify { mockRepository.updateEnforcementMode(EnforcementMode.NOTIFICATION_ONLY) }
    }

    @Test
    fun preferenceReadFailureKeepsStrictAndSetsError() = runTest(testDispatcher) {
        mockkStatic(Log::class)
        every { Log.w(any(), any(), any()) } returns 0
        every { mockRepository.preferencesFlow } returns flow { throw IOException("corrupt") }
        val viewModel = MainViewModel(mockRepository)
        val collectJob = backgroundScope.launch { viewModel.userPreferences.collect { } }
        try {
            assertTrue(viewModel.userPreferences.value.strictMode)
            assertTrue(viewModel.preferencesError.value)
        } finally {
            collectJob.cancel()
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun preferenceWriteFailureSetsErrorAndDoesNotEscape() = runTest(testDispatcher) {
        mockkStatic(Log::class)
        every { Log.w(any(), any(), any()) } returns 0
        try {
            coEvery { mockRepository.updateStrictMode(true) } coAnswers {
                throw IOException("disk full")
            }
            val viewModel = MainViewModel(mockRepository)
            viewModel.setStrictMode(true)
            assertTrue(viewModel.preferencesError.value)

            coEvery { mockRepository.updateStrictMode(true) } returns Unit
            viewModel.setStrictMode(true)
            assertTrue(viewModel.preferencesError.value)

            viewModel.clearPreferencesError()
            assertEquals(false, viewModel.preferencesError.value)
        } finally {
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun testUpdateAppThemeDispatchesToRepo() = runTest(testDispatcher) {
        val viewModel = MainViewModel(mockRepository)
        viewModel.setAppTheme(AppThemeMode.OLED_BLACK)

        coVerify { mockRepository.updateAppTheme(AppThemeMode.OLED_BLACK) }
    }
}
