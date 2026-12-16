package `in`.rahulja.vision202020.platform.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.settings.AppThemeMode
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.ui.breakui.BreakIdeaText
import `in`.rahulja.vision202020.ui.breakui.BreakScreenContent
import `in`.rahulja.vision202020.ui.theme.VisionTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class OverlayManager(private val context: Context) {

    private val windowContext: Context =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                context.createWindowContext(
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    null
                )
            } catch (e: Exception) {
                context
            }
        } else {
            context
        }

    internal var windowManager: WindowManager =
        windowContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var overlayView: View? = null
    private var activeLifecycleOwner: OverlayLifecycleOwner? = null

    // StateFlows for Compose observation
    internal val remainingSecondsFlow: MutableStateFlow<Int> = MutableStateFlow(20)
    internal val totalSecondsFlow: MutableStateFlow<Int> = MutableStateFlow(20)
    internal val strictModeFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)
    internal val snoozeMinutesFlow: MutableStateFlow<Int> = MutableStateFlow(5)
    internal val appThemeFlow: MutableStateFlow<AppThemeMode> = MutableStateFlow(AppThemeMode.OLED_BLACK)
    internal val kindFlow: MutableStateFlow<BreakKind> = MutableStateFlow(BreakKind.SHORT)
    internal val ideaIdFlow: MutableStateFlow<BreakIdeaId?> = MutableStateFlow(null)
    internal val showSuggestionFlow: MutableStateFlow<Boolean> = MutableStateFlow(true)

    internal var currentLayoutParams: WindowManager.LayoutParams? = null
        private set

    private var _isShowing: Boolean = false
    val isShowing: Boolean get() = _isShowing

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun showBreakOverlay(
        remainingSeconds: Int,
        totalSeconds: Int = 20,
        strictMode: Boolean = false,
        snoozeMinutes: Int = 5,
        appTheme: AppThemeMode = AppThemeMode.OLED_BLACK,
        kind: BreakKind = BreakKind.SHORT,
        ideaId: BreakIdeaId? = null,
        showSuggestion: Boolean = true,
        onSkip: () -> Unit,
        onSnooze: () -> Unit
    ) {
        // Settings may change mid-break; keep the visible overlay in step.
        strictModeFlow.value = strictMode
        snoozeMinutesFlow.value = snoozeMinutes
        appThemeFlow.value = appTheme
        totalSecondsFlow.value = totalSeconds
        kindFlow.value = kind
        ideaIdFlow.value = ideaId
        showSuggestionFlow.value = showSuggestion

        // If already showing, verify the overlay is still valid (permission not revoked, view
        // still attached). A detached window would suppress the notification fallback for the
        // rest of the break, so reset and fall through to the normal show path.
        if (_isShowing) {
            if (!canDrawOverlays() || overlayView == null || overlayView?.isAttachedToWindow == false) {
                dismissOverlay()
            } else {
                updateCountdown(remainingSeconds)
                return
            }
        }

        if (!canDrawOverlays()) return

        remainingSecondsFlow.value = remainingSeconds

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val lifecycleOwner = OverlayLifecycleOwner()
        lifecycleOwner.performRestore(null)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        activeLifecycleOwner = lifecycleOwner

        val composeView = ComposeView(windowContext).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                val appTheme by appThemeFlow.collectAsStateWithLifecycle()
                val remainingSeconds by remainingSecondsFlow.collectAsStateWithLifecycle()
                val strictMode by strictModeFlow.collectAsStateWithLifecycle()
                val snoozeMinutes by snoozeMinutesFlow.collectAsStateWithLifecycle()
                val overlayTotalSeconds by totalSecondsFlow.collectAsStateWithLifecycle()
                val kind by kindFlow.collectAsStateWithLifecycle()
                val isLongBreak = kind.isLong
                val ideaId by ideaIdFlow.collectAsStateWithLifecycle()
                val showSuggestion by showSuggestionFlow.collectAsStateWithLifecycle()
                val shortRes = BreakIdeaText.shortResourceId(ideaId)
                val longTitleRes = BreakIdeaText.longTitleResourceId(ideaId)
                val longBodyRes = BreakIdeaText.longBodyResourceId(ideaId)
                val suggestionTitle = if (isLongBreak && longTitleRes != null) stringResource(longTitleRes) else null
                val suggestionText = if (isLongBreak) {
                    if (longBodyRes != null) stringResource(longBodyRes) else null
                } else {
                    if (shortRes != null) stringResource(shortRes) else null
                }
                VisionTheme(appTheme = appTheme) {
                    BreakScreenContent(
                        remainingSeconds = remainingSeconds,
                        totalSeconds = overlayTotalSeconds,
                        strictMode = strictMode,
                        snoozeMinutes = snoozeMinutes,
                        isLongBreak = isLongBreak,
                        suggestionTitle = suggestionTitle,
                        suggestionText = suggestionText,
                        showSuggestion = showSuggestion,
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
            }
        }

        try {
            windowManager.addView(composeView, layoutParams)
            overlayView = composeView
            currentLayoutParams = layoutParams
            _isShowing = true
        } catch (e: Exception) {
            Log.w("OverlayManager", "Failed to show overlay", e)
            lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            _isShowing = false
            overlayView = null
            currentLayoutParams = null
            activeLifecycleOwner = null
        }
    }

    fun updateCountdown(remainingSeconds: Int) {
        // If overlay is no longer valid (permission revoked, window removed), don't update.
        if (!_isShowing || overlayView == null || !canDrawOverlays()) return
        remainingSecondsFlow.value = remainingSeconds
    }

    fun onConfigurationChanged(newConfig: Configuration) {
        if (!_isShowing || overlayView == null || !canDrawOverlays()) return
        try {
            overlayView?.let { view ->
                windowManager.updateViewLayout(view, view.layoutParams)
            }
        } catch (e: Exception) {
            Log.w("OverlayManager", "Failed to update overlay view layout on config change", e)
            // Same stale-window reset: never keep claiming a broken overlay is showing.
            dismissOverlay()
        }
    }

    fun dismissOverlay() {
        if (!_isShowing && overlayView == null) return
        try {
            activeLifecycleOwner?.apply {
                handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
            (overlayView as? ComposeView)?.disposeComposition()
            if (canDrawOverlays()) {
                overlayView?.let { windowManager.removeViewImmediate(it) }
            }
        } catch (e: IllegalArgumentException) {
            // Already detached
        } finally {
            overlayView = null
            currentLayoutParams = null
            activeLifecycleOwner = null
            _isShowing = false
        }
    }

    private class OverlayLifecycleOwner :
        LifecycleOwner,
        SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateRegistryController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

        fun performRestore(savedState: android.os.Bundle?) {
            savedStateRegistryController.performRestore(savedState)
        }

        fun handleLifecycleEvent(event: Lifecycle.Event) {
            lifecycleRegistry.handleLifecycleEvent(event)
        }
    }
}
