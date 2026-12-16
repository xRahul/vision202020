package `in`.rahulja.vision202020.platform.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import `in`.rahulja.vision202020.domain.port.OverlayPresentation
import kotlinx.coroutines.flow.StateFlow

/** Builds the overlay's root View; implemented by UI-layer content via app wiring. */
fun interface OverlayViewFactory {
    fun create(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        savedStateRegistryOwner: SavedStateRegistryOwner,
        presentation: StateFlow<OverlayPresentation>,
        onSkip: () -> Unit,
        onSnooze: () -> Unit
    ): View
}

/** Owns WindowManager attachment, view lifecycle and window layout; no overlay business state. */
internal class OverlayWindowHost(context: Context, private val viewFactory: OverlayViewFactory) {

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

    internal var currentLayoutParams: WindowManager.LayoutParams? = null
        private set

    var isShowing: Boolean = false
        private set

    val isAttached: Boolean get() = overlayView?.isAttachedToWindow == true

    fun attach(presentation: StateFlow<OverlayPresentation>, onSkip: () -> Unit, onSnooze: () -> Unit): Boolean {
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

        val view = viewFactory.create(
            windowContext,
            lifecycleOwner,
            lifecycleOwner,
            presentation,
            onSkip,
            onSnooze
        ).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        }

        return try {
            windowManager.addView(view, layoutParams)
            overlayView = view
            currentLayoutParams = layoutParams
            isShowing = true
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to show overlay", e)
            lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            overlayView = null
            currentLayoutParams = null
            activeLifecycleOwner = null
            isShowing = false
            false
        }
    }

    fun detach(canDrawOverlays: Boolean) {
        if (!isShowing && overlayView == null) return
        try {
            activeLifecycleOwner?.apply {
                handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
            (overlayView as? ComposeView)?.disposeComposition()
            if (canDrawOverlays) {
                overlayView?.let { windowManager.removeViewImmediate(it) }
            }
        } catch (e: IllegalArgumentException) {
            // Already detached
        } finally {
            overlayView = null
            currentLayoutParams = null
            activeLifecycleOwner = null
            isShowing = false
        }
    }

    /** Returns false when updateViewLayout fails (stale window); caller dismisses. */
    fun updateLayout(): Boolean = try {
        overlayView?.let { view ->
            windowManager.updateViewLayout(view, view.layoutParams)
        }
        true
    } catch (e: Exception) {
        Log.w(TAG, "Failed to update overlay view layout on config change", e)
        false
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

    private companion object {
        const val TAG = "OverlayWindowHost"
    }
}
