package `in`.rahulja.vision202020.ui.breakui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.rahulja.vision202020.data.PreferencesRepositoryImpl
import `in`.rahulja.vision202020.data.dataStore
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.service.VisionTimerService
import `in`.rahulja.vision202020.ui.theme.VisionTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch

class BreakActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        configureLockScreenDisplay()

        // The break screen is a blocker: system Back must not dismiss it.
        onBackPressedDispatcher.addCallback(this) {
            // Intentionally swallowed. Skip requires the visible Skip / hold-to-skip control.
        }

        val repository = PreferencesRepositoryImpl(applicationContext.dataStore)
        // Hoisted out of composition (lint). On any read failure emit strict-safe preferences so
        // a mid-stream failure cannot retain a loaded strictMode=false and authorize a skip;
        // null (still loading) stays unloaded until the first emission or this fallback.
        val safePreferencesFlow = repository.preferencesFlow.catch { exception ->
            if (exception is CancellationException) throw exception
            Log.w(TAG, "Preferences read failed; keeping strict defaults", exception)
            emit(UserPreferences(strictMode = true))
        }

        setContent {
            val status by VisionTimerService.timerStatus.collectAsStateWithLifecycle()
            // Null until DataStore emits: the defaults (strict on) must never authorize a skip.
            val loadedPreferences by safePreferencesFlow
                .collectAsStateWithLifecycle<UserPreferences?>(initialValue = null)
            val preferences = loadedPreferences ?: UserPreferences(strictMode = true)
            // Only finish after a break was actually observed: a cold process starts at
            // Idle and must not close the screen before the service restores its state.
            var sawBreak by remember { mutableStateOf(status is TimerStatus.RestBreak) }
            LaunchedEffect(Unit) {
                // Cold start on a stale alert: never leave a blocker screen with no break.
                kotlinx.coroutines.delay(2000)
                if (!sawBreak) finish()
            }
            LaunchedEffect(status) {
                if (status is TimerStatus.RestBreak) {
                    sawBreak = true
                } else if (sawBreak) {
                    finish()
                }
            }
            val breakStatus = status as? TimerStatus.RestBreak
            val remainingSec = breakStatus?.remainingSeconds ?: preferences.restDurationSeconds
            val totalSec = breakStatus?.totalSeconds ?: preferences.restDurationSeconds
            val isLongBreak = breakStatus?.isLongBreak == true
            val shortRes = BreakIdeaText.shortResourceId(breakStatus?.ideaId)
            val longTitleRes = BreakIdeaText.longTitleResourceId(breakStatus?.ideaId)
            val longBodyRes = BreakIdeaText.longBodyResourceId(breakStatus?.ideaId)
            val suggestionTitle = if (isLongBreak && longTitleRes != null) stringResource(longTitleRes) else null
            val suggestionText = if (isLongBreak) {
                if (longBodyRes != null) stringResource(longBodyRes) else null
            } else {
                if (shortRes != null) stringResource(shortRes) else null
            }

            VisionTheme(appTheme = preferences.appTheme) {
                BreakScreenContent(
                    remainingSeconds = remainingSec,
                    totalSeconds = totalSec,
                    strictMode = preferences.strictMode,
                    snoozeMinutes = preferences.snoozeMinutes,
                    isLongBreak = isLongBreak,
                    suggestionTitle = suggestionTitle,
                    suggestionText = suggestionText,
                    showSuggestion = preferences.breakSuggestionsEnabled,
                    onSkip = {
                        if (canSkip(loadedPreferences != null)) {
                            if (breakStatus != null) VisionTimerService.completeBreak(this, fromBreakUi = true)
                            finish()
                        }
                    },
                    onSnooze = {
                        if (breakStatus != null) VisionTimerService.snooze(this)
                        finish()
                    }
                )
            }
        }
    }

    private companion object {
        const val TAG = "BreakActivity"
    }

    private fun configureLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            // Dismiss the keyguard (PIN/pattern lock) so the break screen appears over it.
            window.setFlags(
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD,
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
}

/**
 * A skip that arrives before preferences load cannot be judged against strict mode, so it is ignored.
 * The break screen is the only place allowed to send `fromBreakUi = true`.
 */
internal fun canSkip(preferencesLoaded: Boolean): Boolean = preferencesLoaded
