package `in`.rahulja.vision202020.ui.overlay

import android.content.Context
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import `in`.rahulja.vision202020.domain.port.OverlayPresentation
import `in`.rahulja.vision202020.ui.breakui.BreakIdeaText
import `in`.rahulja.vision202020.ui.breakui.BreakScreenContent
import `in`.rahulja.vision202020.ui.theme.VisionTheme
import kotlinx.coroutines.flow.StateFlow

/** Creates the Compose overlay content rendered inside the platform WindowManager host. */
fun createBreakOverlayView(
    context: Context,
    lifecycleOwner: LifecycleOwner,
    savedStateRegistryOwner: SavedStateRegistryOwner,
    state: StateFlow<OverlayPresentation>,
    onSkip: () -> Unit,
    onSnooze: () -> Unit
): View = ComposeView(context).apply {
    setViewTreeLifecycleOwner(lifecycleOwner)
    setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
    setContent {
        val presentation by state.collectAsStateWithLifecycle()
        val shortRes = BreakIdeaText.shortResourceId(presentation.ideaId)
        val longTitleRes = BreakIdeaText.longTitleResourceId(presentation.ideaId)
        val longBodyRes = BreakIdeaText.longBodyResourceId(presentation.ideaId)
        val suggestionTitle = if (presentation.kind.isLong && longTitleRes != null) {
            stringResource(longTitleRes)
        } else {
            null
        }
        val suggestionText = if (presentation.kind.isLong) {
            if (longBodyRes != null) stringResource(longBodyRes) else null
        } else {
            if (shortRes != null) stringResource(shortRes) else null
        }
        VisionTheme(appTheme = presentation.appTheme) {
            BreakScreenContent(
                remainingSeconds = presentation.remainingSeconds,
                totalSeconds = presentation.totalSeconds,
                strictMode = presentation.strictMode,
                snoozeMinutes = presentation.snoozeMinutes,
                kind = presentation.kind,
                suggestionTitle = suggestionTitle,
                suggestionText = suggestionText,
                showSuggestion = presentation.showSuggestion,
                onSkip = onSkip,
                onSnooze = onSnooze
            )
        }
    }
}
