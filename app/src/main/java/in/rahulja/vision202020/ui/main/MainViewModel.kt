package `in`.rahulja.vision202020.ui.main

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.rahulja.vision202020.data.AppThemeMode
import `in`.rahulja.vision202020.data.EnforcementMode
import `in`.rahulja.vision202020.data.PreferencesRepository
import `in`.rahulja.vision202020.data.UserPreferences
import `in`.rahulja.vision202020.domain.TimerStatus
import `in`.rahulja.vision202020.service.VisionTimerService
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(private val repository: PreferencesRepository) : ViewModel() {

    val timerStatus: StateFlow<TimerStatus> = VisionTimerService.timerStatus

    private val _preferencesError = MutableStateFlow(false)
    val preferencesError: StateFlow<Boolean> = _preferencesError.asStateFlow()

    val userPreferences: StateFlow<UserPreferences> = repository.preferencesFlow
        .catch { exception ->
            if (exception is IOException) {
                Log.w(TAG, "Preferences read failed; previous settings still active", exception)
                _preferencesError.value = true
            } else {
                throw exception
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferences(strictMode = true)
        )

    fun clearPreferencesError() {
        _preferencesError.value = false
    }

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
                _preferencesError.value = true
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

    fun setVibrationEnabled(enabled: Boolean) = updatePreference { repository.updateVibrationEnabled(enabled) }

    fun setAppTheme(theme: AppThemeMode) = updatePreference { repository.updateAppTheme(theme) }

    fun setStartOnBoot(enabled: Boolean) = updatePreference { repository.updateStartOnBoot(enabled) }
}
