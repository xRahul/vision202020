package `in`.rahulja.vision202020.platform.overlay

import android.content.Context
import android.provider.Settings
import `in`.rahulja.vision202020.domain.port.BreakOverlay
import `in`.rahulja.vision202020.domain.port.OverlayPresentation

/**
 * Coordinates overlay presentation state with the window host. The actual content View
 * comes from an injected [OverlayViewFactory], keeping platform code independent of UI.
 */
class OverlayManager(private val context: Context, viewFactory: OverlayViewFactory) : BreakOverlay {

    internal val statusAdapter = OverlayStatusAdapter()
    internal val windowHost = OverlayWindowHost(context, viewFactory)

    override val isShowing: Boolean get() = windowHost.isShowing

    override fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    override fun showBreakOverlay(presentation: OverlayPresentation, onSkip: () -> Unit, onSnooze: () -> Unit) {
        // Settings may change mid-break; keep the visible overlay in step.
        statusAdapter.update(presentation)

        // If already showing, verify the overlay is still valid (permission not revoked, view
        // still attached). A detached window would suppress the notification fallback for the
        // rest of the break, so reset and fall through to the normal show path.
        if (windowHost.isShowing) {
            if (!canDrawOverlays() || !windowHost.isAttached) {
                dismissOverlay()
            } else {
                updateCountdown(presentation.remainingSeconds)
                return
            }
        }

        if (!canDrawOverlays()) return

        windowHost.attach(
            presentation = statusAdapter.presentation,
            onSkip = {
                dismissOverlay()
                onSkip()
            },
            onSnooze = {
                dismissOverlay()
                onSnooze()
            }
        )
    }

    override fun updateCountdown(remainingSeconds: Int) {
        // If overlay is no longer valid (permission revoked, window removed), don't update.
        if (!windowHost.isShowing || !windowHost.isAttached || !canDrawOverlays()) return
        statusAdapter.updateCountdown(remainingSeconds)
    }

    override fun onConfigurationChanged() {
        if (!windowHost.isShowing || !windowHost.isAttached || !canDrawOverlays()) return
        if (!windowHost.updateLayout()) {
            // Same stale-window reset: never keep claiming a broken overlay is showing.
            dismissOverlay()
        }
    }

    override fun dismissOverlay() {
        windowHost.detach(canDrawOverlays())
    }
}
