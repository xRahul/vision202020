package `in`.rahulja.vision202020.domain.port

import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.settings.AppThemeMode
import `in`.rahulja.vision202020.domain.timer.BreakKind

/** Immutable overlay content state observed by the overlay view. */
data class OverlayPresentation(
    val remainingSeconds: Int = 20,
    val totalSeconds: Int = 20,
    val strictMode: Boolean = false,
    val snoozeMinutes: Int = 5,
    val appTheme: AppThemeMode = AppThemeMode.OLED_BLACK,
    val kind: BreakKind = BreakKind.SHORT,
    val ideaId: BreakIdeaId? = null,
    val showSuggestion: Boolean = true
)

/** SYSTEM_ALERT_WINDOW break blocker boundary. */
interface BreakOverlay {
    val isShowing: Boolean

    fun canDrawOverlays(): Boolean

    fun showBreakOverlay(presentation: OverlayPresentation, onSkip: () -> Unit, onSnooze: () -> Unit)

    fun updateCountdown(remainingSeconds: Int)

    fun onConfigurationChanged()

    fun dismissOverlay()
}
