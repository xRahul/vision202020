package `in`.rahulja.vision202020.ui.settings

import `in`.rahulja.vision202020.domain.settings.AppThemeMode
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.VibrationIntensity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * All settings-screen callbacks as one typed holder, replacing the former
 * 15-parameter callback list. Adding a setting adds one field here and one
 * section in `SettingsSections.kt`.
 */
data class SettingsActions(
    val onWorkDurationChanged: (Int) -> Unit,
    val onRestDurationChanged: (Int) -> Unit,
    val onNaturalBreakChanged: (Int) -> Unit,
    val onSnoozeChanged: (Int) -> Unit,
    val onEnforcementModeChanged: (EnforcementMode) -> Unit,
    val onStrictModeChanged: (Boolean) -> Unit,
    val onSoundChanged: (Boolean) -> Unit,
    val onVibrationIntensityChanged: (VibrationIntensity) -> Unit,
    val onStartOnBootChanged: (Boolean) -> Unit,
    val onAppThemeChanged: (AppThemeMode) -> Unit,
    val onLongBreaksEnabledChanged: (Boolean) -> Unit = {},
    val onLongBreakIntervalChanged: (Int) -> Unit = {},
    val onLongBreakDurationChanged: (Int) -> Unit = {},
    val onBreakSuggestionsChanged: (Boolean) -> Unit = {},
    val onVibrationPreview: (VibrationIntensity) -> Unit = {},
    val preferencesErrorEvents: Flow<Unit> = emptyFlow(),
    val onBack: () -> Unit = {}
)
