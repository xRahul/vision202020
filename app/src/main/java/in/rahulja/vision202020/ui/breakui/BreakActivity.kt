package `in`.rahulja.vision202020.ui.breakui

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.rahulja.vision202020.app.appContainer
import `in`.rahulja.vision202020.domain.settings.STRICT_SAFE_PREFERENCES
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.ui.theme.VisionTheme

class BreakActivity : ComponentActivity() {

    private val viewModel: BreakViewModel by viewModels(
        factoryProducer = {
            object : ViewModelProvider.Factory {
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    val container = appContainer()
                    return BreakViewModel(
                        container.preferencesRepository,
                        container.timerStateStore,
                        container.timerCommands
                    ) as T
                }
            }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        configureLockScreenDisplay()

        // The break screen is a blocker: system Back must not dismiss it.
        onBackPressedDispatcher.addCallback(this) {
            // Intentionally swallowed. Skip requires the visible Skip / hold-to-skip control.
        }

        setContent {
            val status by viewModel.status.collectAsStateWithLifecycle()
            // Null until DataStore emits: the defaults (strict on) must never authorize a skip.
            val loadedPreferences by viewModel.preferences.collectAsStateWithLifecycle()
            val preferences = loadedPreferences ?: STRICT_SAFE_PREFERENCES
            val shouldFinish by viewModel.shouldFinish.collectAsStateWithLifecycle()
            LaunchedEffect(shouldFinish) {
                if (shouldFinish) finish()
            }

            val breakStatus = status as? TimerStatus.RestBreak
            val remainingSec = breakStatus?.remainingSeconds ?: preferences.restDurationSeconds
            val totalSec = breakStatus?.totalSeconds ?: preferences.restDurationSeconds
            val isLongBreak = breakStatus?.kind?.isLong == true
            val shortRes = BreakIdeaText.shortResourceId(breakStatus?.ideaId)
            val longTitleRes = BreakIdeaText.longTitleResourceId(breakStatus?.ideaId)
            val longBodyRes = BreakIdeaText.longBodyResourceId(breakStatus?.ideaId)
            val suggestionTitle = if (isLongBreak && longTitleRes != null) stringResource(longTitleRes) else null
            val suggestionText = if (isLongBreak) {
                if (longBodyRes != null) stringResource(longBodyRes) else null
            } else {
                if (shortRes != null) stringResource(shortRes) else null
            }

            VisionTheme(appTheme = preferences.appTheme, darkSystemBars = true) {
                BreakScreenContent(
                    remainingSeconds = remainingSec,
                    totalSeconds = totalSec,
                    strictMode = preferences.strictMode,
                    snoozeMinutes = preferences.snoozeMinutes,
                    kind = breakStatus?.kind ?: BreakKind.SHORT,
                    suggestionTitle = suggestionTitle,
                    suggestionText = suggestionText,
                    showSuggestion = preferences.breakSuggestionsEnabled,
                    onSkip = viewModel::onSkip,
                    onSnooze = viewModel::onSnooze
                )
            }
        }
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
