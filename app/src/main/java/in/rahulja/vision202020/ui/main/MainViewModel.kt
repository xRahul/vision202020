package `in`.rahulja.vision202020.ui.main

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.rahulja.vision202020.domain.port.TimerCommands
import `in`.rahulja.vision202020.domain.settings.AppThemeMode
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.STRICT_SAFE_PREFERENCES
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.VibrationIntensity
import `in`.rahulja.vision202020.domain.settings.strictSafeCopy
import `in`.rahulja.vision202020.domain.settings.strictSafeOnError
import `in`.rahulja.vision202020.domain.timer.TimerStateStore
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(
    private val repository: PreferencesRepository,
    timerStateStore: TimerStateStore,
    private val timerCommands: TimerCommands
) : ViewModel() {

    val timerStatus: StateFlow<TimerStatus> = timerStateStore.state

    private val _preferencesErrorEvents = MutableSharedFlow<Unit>(replay = 0, extraBufferCapacity = 8)
    val preferencesErrorEvents: SharedFlow<Unit> = _preferencesErrorEvents.asSharedFlow()

    /** One event per failure: unlike a Boolean flag, a second failure is never swallowed. */
    internal fun signalPreferencesError() {
        _preferencesErrorEvents.tryEmit(Unit)
    }

    private var lastKnownPreferences = STRICT_SAFE_PREFERENCES

    val userPreferences: StateFlow<UserPreferences> = repository.preferencesFlow
        .onEach { lastKnownPreferences = it }
        // Fail closed: retain last-known values but never retain a non-strict mode after a
        // mid-stream failure. Before any emission this is the strict-safe initial value.
        .strictSafeOnError(
            fallback = { lastKnownPreferences.strictSafeCopy() },
            onError = { exception ->
                Log.w(TAG, "Preferences read failed; forcing strict mode on last-known settings", exception)
                signalPreferencesError()
            }
        )
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = STRICT_SAFE_PREFERENCES
        )

    /** Combined immutable screen state for the main screen (single collection point). */
    val uiState: StateFlow<MainUiState> = combine(timerStatus, userPreferences) { status, preferences ->
        MainUiState(status = status, preferences = preferences)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(preferences = STRICT_SAFE_PREFERENCES)
    )

    private companion object {
        const val TAG = "MainViewModel"
    }

    private fun updatePreference(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Preference write failed", e)
                signalPreferencesError()
            }
        }
    }

    fun setWorkDuration(minutes: Int) = updatePreference { repository.updateWorkDuration(minutes) }

    fun setRestDuration(seconds: Int) = updatePreference { repository.updateRestDuration(seconds) }

    fun setNaturalBreakMinutes(minutes: Int) = updatePreference { repository.updateNaturalBreakMinutes(minutes) }

    fun setSnoozeMinutes(minutes: Int) = updatePreference { repository.updateSnoozeMinutes(minutes) }

    fun setEnforcementMode(mode: EnforcementMode) = updatePreference { repository.updateEnforcementMode(mode) }

    fun setStrictMode(enabled: Boolean) = updatePreference { repository.updateStrictMode(enabled) }

    fun setSoundEnabled(enabled: Boolean) = updatePreference { repository.updateSoundEnabled(enabled) }

    fun setVibrationIntensity(intensity: VibrationIntensity) = updatePreference { repository.updateVibrationIntensity(intensity) }

    fun setAppTheme(theme: AppThemeMode) = updatePreference { repository.updateAppTheme(theme) }

    fun setStartOnBoot(enabled: Boolean) = updatePreference { repository.updateStartOnBoot(enabled) }

    fun setLongBreaksEnabled(enabled: Boolean) = updatePreference { repository.updateLongBreaksEnabled(enabled) }

    fun setLongBreakIntervalCycles(cycles: Int) = updatePreference { repository.updateLongBreakIntervalCycles(cycles) }

    fun setLongBreakDurationMinutes(minutes: Int) = updatePreference { repository.updateLongBreakDurationMinutes(minutes) }

    fun setBreakSuggestionsEnabled(enabled: Boolean) = updatePreference { repository.updateBreakSuggestionsEnabled(enabled) }

    fun startTimer() = timerCommands.start()

    fun pauseTimer() = timerCommands.pause()

    fun resumeTimer() = timerCommands.resume()

    fun resetTimer() = timerCommands.reset()

    fun stopTimer() = timerCommands.stop()

    fun triggerBreak() = timerCommands.triggerBreak()
}
