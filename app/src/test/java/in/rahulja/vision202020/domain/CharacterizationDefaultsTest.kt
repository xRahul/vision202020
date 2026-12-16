package `in`.rahulja.vision202020.domain

import `in`.rahulja.vision202020.domain.settings.AppThemeMode
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.PreferenceLimits
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.VibrationIntensity
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pins the no-regression defaults contract (plan §9) against accidental drift. */
class CharacterizationDefaultsTest {

    @Test
    fun `default preferences match the shipped contract`() {
        val prefs = UserPreferences()
        assertEquals(20, prefs.workDurationMinutes)
        assertEquals(20, prefs.restDurationSeconds)
        assertEquals(5, prefs.naturalBreakMinutes)
        assertEquals(5, prefs.snoozeMinutes)
        assertEquals(EnforcementMode.BLOCKER_OVERLAY, prefs.enforcementMode)
        assertEquals(false, prefs.strictMode)
        assertEquals(true, prefs.soundEnabled)
        assertEquals(VibrationIntensity.MEDIUM, prefs.vibrationIntensity)
        assertEquals(AppThemeMode.OLED_BLACK, prefs.appTheme)
        assertEquals(false, prefs.startOnBoot)
        assertEquals(false, prefs.longBreaksEnabled)
        assertEquals(3, prefs.longBreakIntervalCycles)
        assertEquals(5, prefs.longBreakDurationMinutes)
        assertEquals(true, prefs.breakSuggestionsEnabled)
    }

    @Test
    fun `strict-safe preferences are strict with shipped defaults`() {
        val safe = UserPreferences(strictMode = true)
        assertEquals(true, safe.strictMode)
        assertEquals(20, safe.workDurationMinutes)
        assertEquals(20, safe.restDurationSeconds)
        assertEquals(5, safe.naturalBreakMinutes)
        assertEquals(5, safe.snoozeMinutes)
        assertEquals(false, safe.longBreaksEnabled)
        assertEquals(3, safe.longBreakIntervalCycles)
        assertEquals(5, safe.longBreakDurationMinutes)
        assertEquals(true, safe.breakSuggestionsEnabled)
    }

    @Test
    fun `preference limits match the settings ranges`() {
        assertEquals(10..30, PreferenceLimits.WORK_MINUTES)
        assertEquals(15..60, PreferenceLimits.REST_SECONDS)
        assertEquals(2..15, PreferenceLimits.NATURAL_BREAK_MINUTES)
        assertEquals(1..10, PreferenceLimits.SNOOZE_MINUTES)
        assertEquals(2..6, PreferenceLimits.LONG_BREAK_INTERVAL_CYCLES)
        assertEquals(1..15, PreferenceLimits.LONG_BREAK_DURATION_MINUTES)
    }
}
