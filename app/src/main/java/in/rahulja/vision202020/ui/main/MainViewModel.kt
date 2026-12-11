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

    fun setWorkDuration(minutes: Int) {
        viewModelScope.launch {
            repository.updateWorkDuration(minutes)
        }
    }

    fun setRestDuration(seconds: Int) {
        viewModelScope.launch {
            repository.updateRestDuration(seconds)
        }
    }

    fun setNaturalBreakMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.updateNaturalBreakMinutes(minutes)
        }
    }

    fun setSnoozeMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.updateSnoozeMinutes(minutes)
        }
    }

    fun setEnforcementMode(mode: EnforcementMode) {
        viewModelScope.launch {
            repository.updateEnforcementMode(mode)
        }
    }

    fun setStrictMode(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateStrictMode(enabled)
        }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSoundEnabled(enabled)
        }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVibrationEnabled(enabled)
        }
    }

    fun setAppTheme(theme: AppThemeMode) {
        viewModelScope.launch {
            repository.updateAppTheme(theme)
        }
    }

    fun setStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateStartOnBoot(enabled)
        }
    }
}
