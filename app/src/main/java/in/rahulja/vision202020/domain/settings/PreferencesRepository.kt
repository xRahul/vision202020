package `in`.rahulja.vision202020.domain.settings

import kotlinx.coroutines.flow.Flow

interface PreferencesRepository {
    val preferencesFlow: Flow<UserPreferences>
    suspend fun updateWorkDuration(minutes: Int)
    suspend fun updateRestDuration(seconds: Int)
    suspend fun updateNaturalBreakMinutes(minutes: Int)
    suspend fun updateSnoozeMinutes(minutes: Int)
    suspend fun updateEnforcementMode(mode: EnforcementMode)
    suspend fun updateStrictMode(enabled: Boolean)
    suspend fun updateSoundEnabled(enabled: Boolean)
    suspend fun updateVibrationIntensity(intensity: VibrationIntensity)
    suspend fun updateAppTheme(theme: AppThemeMode)
    suspend fun updateStartOnBoot(enabled: Boolean)
    suspend fun updateLongBreaksEnabled(enabled: Boolean)
    suspend fun updateLongBreakIntervalCycles(cycles: Int)
    suspend fun updateLongBreakDurationMinutes(minutes: Int)
    suspend fun updateBreakSuggestionsEnabled(enabled: Boolean)
}
