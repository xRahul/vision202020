package `in`.rahulja.vision202020.data
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import `in`.rahulja.vision202020.data.preferences.DataStorePreferencesRepository
import `in`.rahulja.vision202020.domain.settings.AppThemeMode
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.PreferenceLimits
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.VibrationIntensity
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class PreferencesRepositoryTest {

    @get:Rule
    val tmpFolder: TemporaryFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher + Job())

    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: PreferencesRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tmpFolder.newFile("test_preferences.preferences_pb") }
        )
        repository = DataStorePreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        testScope.cancel()
    }

    @Test
    fun testDefaultPreferencesValues() = runTest(testDispatcher) {
        val prefs = repository.preferencesFlow.first()
        assertEquals(20, prefs.workDurationMinutes)
        assertEquals(20, prefs.restDurationSeconds)
        assertEquals(5, prefs.naturalBreakMinutes)
        assertEquals(5, prefs.snoozeMinutes)
        assertEquals(EnforcementMode.BLOCKER_OVERLAY, prefs.enforcementMode)
        assertEquals(false, prefs.strictMode)
        assertEquals(true, prefs.soundEnabled)
        assertEquals(VibrationIntensity.MEDIUM, prefs.vibrationIntensity)
        assertEquals(AppThemeMode.OLED_BLACK, prefs.appTheme)
    }

    @Test
    fun testUpdatePreferences() = runTest(testDispatcher) {
        repository.updateWorkDuration(25)
        repository.updateRestDuration(30)
        repository.updateNaturalBreakMinutes(10)
        repository.updateSnoozeMinutes(10)
        repository.updateEnforcementMode(EnforcementMode.NOTIFICATION_ONLY)
        repository.updateStrictMode(true)
        repository.updateAppTheme(AppThemeMode.LIGHT)

        val updated = repository.preferencesFlow.first()
        assertEquals(25, updated.workDurationMinutes)
        assertEquals(30, updated.restDurationSeconds)
        assertEquals(10, updated.naturalBreakMinutes)
        assertEquals(10, updated.snoozeMinutes)
        assertEquals(EnforcementMode.NOTIFICATION_ONLY, updated.enforcementMode)
        assertTrue(updated.strictMode)
        assertEquals(AppThemeMode.LIGHT, updated.appTheme)
    }

    @Test
    fun outOfRangeValuesAreClamped() = runTest(testDispatcher) {
        repository.updateWorkDuration(0)
        repository.updateRestDuration(99999)
        repository.updateNaturalBreakMinutes(-4)
        repository.updateSnoozeMinutes(1000)
        val written = repository.preferencesFlow.first()
        assertEquals(PreferenceLimits.WORK_MINUTES.first, written.workDurationMinutes)
        assertEquals(PreferenceLimits.REST_SECONDS.last, written.restDurationSeconds)
        assertEquals(PreferenceLimits.NATURAL_BREAK_MINUTES.first, written.naturalBreakMinutes)
        assertEquals(PreferenceLimits.SNOOZE_MINUTES.last, written.snoozeMinutes)
    }

    @Test
    fun outOfRangeStoredValuesAreClampedOnRead() = runTest(testDispatcher) {
        dataStore.edit {
            it[intPreferencesKey("work_duration_minutes")] = 0
            it[intPreferencesKey("rest_duration_seconds")] = 99999
        }
        val prefs = repository.preferencesFlow.first()
        assertEquals(PreferenceLimits.WORK_MINUTES.first, prefs.workDurationMinutes)
        assertEquals(PreferenceLimits.REST_SECONDS.last, prefs.restDurationSeconds)
    }

    @Test
    fun preferenceReadIOExceptionRethrows() = runTest(testDispatcher) {
        mockkStatic(Log::class)
        every { Log.e(any(), any(), any()) } returns 0
        try {
            val failingDataStore = mockk<DataStore<Preferences>>(relaxed = true)
            every { failingDataStore.data } returns flow { throw IOException("corrupt") }
            val failingRepository = DataStorePreferencesRepository(failingDataStore)
            try {
                failingRepository.preferencesFlow.first()
                fail("expected IOException")
            } catch (expected: IOException) {
                assertEquals("corrupt", expected.message)
            }
        } finally {
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun vibrationIntensityRoundTrips() = runTest(testDispatcher) {
        repository.updateVibrationIntensity(VibrationIntensity.HIGH)
        assertEquals(VibrationIntensity.HIGH, repository.preferencesFlow.first().vibrationIntensity)
        repository.updateVibrationIntensity(VibrationIntensity.OFF)
        assertEquals(VibrationIntensity.OFF, repository.preferencesFlow.first().vibrationIntensity)
    }

    @Test
    fun legacyVibrationFalseMigratesToOff() = runTest(testDispatcher) {
        dataStore.edit { it[booleanPreferencesKey("vibration_enabled")] = false }
        assertEquals(VibrationIntensity.OFF, repository.preferencesFlow.first().vibrationIntensity)
    }

    @Test
    fun legacyVibrationTrueMigratesToMedium() = runTest(testDispatcher) {
        dataStore.edit { it[booleanPreferencesKey("vibration_enabled")] = true }
        assertEquals(VibrationIntensity.MEDIUM, repository.preferencesFlow.first().vibrationIntensity)
    }

    @Test
    fun invalidStoredIntensityFallsBackToLegacy() = runTest(testDispatcher) {
        dataStore.edit {
            it[stringPreferencesKey("vibration_intensity")] = "BOGUS"
            it[booleanPreferencesKey("vibration_enabled")] = false
        }
        assertEquals(VibrationIntensity.OFF, repository.preferencesFlow.first().vibrationIntensity)
    }

    @Test
    fun invalidStoredIntensityWithLegacyTrueMigratesToMedium() = runTest(testDispatcher) {
        dataStore.edit {
            it[stringPreferencesKey("vibration_intensity")] = "BOGUS"
            it[booleanPreferencesKey("vibration_enabled")] = true
        }
        assertEquals(VibrationIntensity.MEDIUM, repository.preferencesFlow.first().vibrationIntensity)
    }

    @Test
    fun validStoredIntensityWinsOverLegacy() = runTest(testDispatcher) {
        dataStore.edit {
            it[stringPreferencesKey("vibration_intensity")] = "HIGH"
            it[booleanPreferencesKey("vibration_enabled")] = false
        }
        assertEquals(VibrationIntensity.HIGH, repository.preferencesFlow.first().vibrationIntensity)
    }

    @Test
    fun updateVibrationIntensityDualWritesLegacyBoolean() = runTest(testDispatcher) {
        repository.updateVibrationIntensity(VibrationIntensity.OFF)
        assertEquals(false, dataStore.data.first()[booleanPreferencesKey("vibration_enabled")])
        repository.updateVibrationIntensity(VibrationIntensity.LOW)
        assertEquals(true, dataStore.data.first()[booleanPreferencesKey("vibration_enabled")])
    }

    @Test
    fun longBreakAndSuggestionDefaults() = runTest(testDispatcher) {
        val prefs = repository.preferencesFlow.first()
        org.junit.Assert.assertFalse(prefs.longBreaksEnabled)
        assertEquals(3, prefs.longBreakIntervalCycles)
        assertEquals(5, prefs.longBreakDurationMinutes)
        assertTrue(prefs.breakSuggestionsEnabled)
    }

    @Test
    fun longBreakPreferencesRoundTripAndClamp() = runTest(testDispatcher) {
        repository.updateLongBreaksEnabled(true)
        repository.updateLongBreakIntervalCycles(5)
        repository.updateLongBreakDurationMinutes(10)
        repository.updateBreakSuggestionsEnabled(false)
        val prefs = repository.preferencesFlow.first()
        assertTrue(prefs.longBreaksEnabled)
        assertEquals(5, prefs.longBreakIntervalCycles)
        assertEquals(10, prefs.longBreakDurationMinutes)
        org.junit.Assert.assertFalse(prefs.breakSuggestionsEnabled)

        repository.updateLongBreakIntervalCycles(99)
        repository.updateLongBreakDurationMinutes(0)
        val clamped = repository.preferencesFlow.first()
        assertEquals(PreferenceLimits.LONG_BREAK_INTERVAL_CYCLES.last, clamped.longBreakIntervalCycles)
        assertEquals(PreferenceLimits.LONG_BREAK_DURATION_MINUTES.first, clamped.longBreakDurationMinutes)
    }

    @Test
    fun storedLongBreakValuesClampOnRead() = runTest(testDispatcher) {
        dataStore.edit {
            it[intPreferencesKey("long_break_interval_cycles")] = 999
            it[intPreferencesKey("long_break_duration_minutes")] = -5
        }
        val prefs = repository.preferencesFlow.first()
        assertEquals(PreferenceLimits.LONG_BREAK_INTERVAL_CYCLES.last, prefs.longBreakIntervalCycles)
        assertEquals(PreferenceLimits.LONG_BREAK_DURATION_MINUTES.first, prefs.longBreakDurationMinutes)
    }
}
