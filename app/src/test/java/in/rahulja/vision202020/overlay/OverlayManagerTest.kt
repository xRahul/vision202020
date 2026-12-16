package `in`.rahulja.vision202020.overlay

import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.port.OverlayPresentation
import `in`.rahulja.vision202020.domain.settings.AppThemeMode
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.platform.overlay.OverlayManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
class OverlayManagerTest {

    private lateinit var context: Context
    private lateinit var overlayManager: OverlayManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        overlayManager = OverlayManager(context) { _, _, _, _, _, _ -> View(context) }
    }

    private fun show(presentation: OverlayPresentation = OverlayPresentation(), onSkip: () -> Unit = {}, onSnooze: () -> Unit = {}) {
        overlayManager.showBreakOverlay(presentation, onSkip, onSnooze)
    }

    @Test
    fun testOverlayPermissionCheck() {
        ShadowSettings.setCanDrawOverlays(false)
        assertFalse("Should be false when overlay permission not granted", overlayManager.canDrawOverlays())

        ShadowSettings.setCanDrawOverlays(true)
        assertTrue("Should be true when overlay permission granted", overlayManager.canDrawOverlays())
    }

    @Test
    fun testShowAndDismissOverlay() {
        ShadowSettings.setCanDrawOverlays(true)

        assertFalse(overlayManager.isShowing)

        show(OverlayPresentation(remainingSeconds = 20))
        assertTrue(overlayManager.isShowing)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            assertEquals(
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
                overlayManager.windowHost.currentLayoutParams?.layoutInDisplayCutoutMode
            )
        }

        overlayManager.dismissOverlay()
        assertFalse(overlayManager.isShowing)

        // Idempotent dismiss
        overlayManager.dismissOverlay()
        assertFalse(overlayManager.isShowing)
    }

    @Test
    fun testShowOverlayWithoutPermissionDoesNotShow() {
        ShadowSettings.setCanDrawOverlays(false)

        show(OverlayPresentation(remainingSeconds = 20))
        assertFalse("Overlay must not show without permission", overlayManager.isShowing)
    }

    @Test
    fun testOnConfigurationChangedWhenShowingAndNotShowing() {
        ShadowSettings.setCanDrawOverlays(true)

        // When not showing, calling onConfigurationChanged is a safe no-op
        overlayManager.onConfigurationChanged()

        // Show overlay
        show(OverlayPresentation(remainingSeconds = 20))
        assertTrue(overlayManager.isShowing)

        // When showing, calling onConfigurationChanged updates view layout smoothly
        overlayManager.onConfigurationChanged()
        assertTrue(overlayManager.isShowing)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            assertEquals(
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
                overlayManager.windowHost.currentLayoutParams?.layoutInDisplayCutoutMode
            )
        }

        overlayManager.dismissOverlay()
        assertFalse(overlayManager.isShowing)
    }

    @Test
    fun settingsChangeWhileShowingUpdatesContent() {
        ShadowSettings.setCanDrawOverlays(true)
        show(OverlayPresentation(remainingSeconds = 20))
        val initial = overlayManager.statusAdapter.presentation.value
        assertFalse(initial.strictMode)

        show(
            OverlayPresentation(
                remainingSeconds = 12,
                strictMode = true,
                snoozeMinutes = 9,
                appTheme = AppThemeMode.LIGHT
            )
        )

        val updated = overlayManager.statusAdapter.presentation.value
        assertTrue(updated.strictMode)
        assertEquals(9, updated.snoozeMinutes)
        assertEquals(AppThemeMode.LIGHT, updated.appTheme)
        assertEquals(12, updated.remainingSeconds)
    }

    @Test
    fun totalSecondsUpdatesWhileShowing() {
        ShadowSettings.setCanDrawOverlays(true)
        show(OverlayPresentation(remainingSeconds = 20, totalSeconds = 20))
        assertEquals(20, overlayManager.statusAdapter.presentation.value.totalSeconds)

        show(OverlayPresentation(remainingSeconds = 20, totalSeconds = 40))

        assertEquals(40, overlayManager.statusAdapter.presentation.value.totalSeconds)
        overlayManager.dismissOverlay()
    }

    @Test
    fun longBreakIdeaAndSuggestionUpdateWhileShowing() {
        ShadowSettings.setCanDrawOverlays(true)
        show(OverlayPresentation(remainingSeconds = 20))
        val initial = overlayManager.statusAdapter.presentation.value
        assertEquals(BreakKind.SHORT, initial.kind)
        assertEquals(null, initial.ideaId)
        assertEquals(true, initial.showSuggestion)

        show(
            OverlayPresentation(
                remainingSeconds = 125,
                totalSeconds = 300,
                kind = BreakKind.LONG,
                ideaId = BreakIdeaId.LONG_LOOK_FAR,
                showSuggestion = false
            )
        )

        val updated = overlayManager.statusAdapter.presentation.value
        assertTrue(updated.kind.isLong)
        assertEquals(BreakIdeaId.LONG_LOOK_FAR, updated.ideaId)
        assertEquals(false, updated.showSuggestion)
        assertEquals(125, updated.remainingSeconds)
        assertEquals(300, updated.totalSeconds)
        overlayManager.dismissOverlay()
    }

    @Test
    fun addViewFailureDestroysLifecycle() {
        ShadowSettings.setCanDrawOverlays(true)
        val failing = mockk<WindowManager>(relaxed = true)
        val added = slot<View>()
        every { failing.addView(capture(added), any()) } throws RuntimeException("refused")
        overlayManager.windowHost.windowManager = failing

        show(OverlayPresentation(remainingSeconds = 20))

        assertFalse(overlayManager.isShowing)
        assertEquals(
            Lifecycle.State.DESTROYED,
            added.captured.findViewTreeLifecycleOwner()!!.lifecycle.currentState
        )
    }
}
