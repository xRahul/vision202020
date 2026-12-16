package `in`.rahulja.vision202020.ui.main

import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus

/** Immutable main-screen state: timer status + preferences, combined by [MainViewModel]. */
data class MainUiState(val status: TimerStatus = TimerStatus.Idle, val preferences: UserPreferences)
