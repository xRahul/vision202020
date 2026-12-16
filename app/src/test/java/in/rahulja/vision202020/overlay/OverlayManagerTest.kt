package `in`.rahulja.vision202020.overlay
import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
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
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
class OverlayManagerTest {

    private lateinit var context: Context
    private lateinit var overlayManager: OverlayManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        overlayManager = OverlayManager(context)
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

        overlayManager.showBreakOverlay(
            remainingSeconds = 20,
            onSkip = {},
            onSnooze = {}
        )
        assertTrue(overlayManager.isShowing)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            assertEquals(
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
                overlayManager.currentLayoutParams?.layoutInDisplayCutoutMode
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

        overlayManager.showBreakOverlay(
            remainingSeconds = 20,
            onSkip = {},
            onSnooze = {}
        )
        assertFalse("Overlay must not show without permission", overlayManager.isShowing)
    }

    @Test
    fun testOnConfigurationChangedWhenShowingAndNotShowing() {
        ShadowSettings.setCanDrawOverlays(true)

        // When not showing, calling onConfigurationChanged is a safe no-op
        val config = android.content.res.Configuration()
        overlayManager.onConfigurationChanged(config)

        // Show overlay
        overlayManager.showBreakOverlay(
            remainingSeconds = 20,
            onSkip = {},
            onSnooze = {}
        )
        assertTrue(overlayManager.isShowing)

        // When showing, calling onConfigurationChanged updates view layout smoothly
        overlayManager.onConfigurationChanged(config)
        assertTrue(overlayManager.isShowing)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            assertEquals(
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
                overlayManager.currentLayoutParams?.layoutInDisplayCutoutMode
            )
        }

        overlayManager.dismissOverlay()
        assertFalse(overlayManager.isShowing)
    }

    @Test
    fun settingsChangeWhileShowingUpdatesContent() {
        ShadowSettings.setCanDrawOverlays(true)
        overlayManager.showBreakOverlay(remainingSeconds = 20, onSkip = {}, onSnooze = {})
        assertFalse(overlayManager.strictModeFlow.value)

        overlayManager.showBreakOverlay(
            remainingSeconds = 12,
            strictMode = true,
            snoozeMinutes = 9,
            appTheme = AppThemeMode.LIGHT,
            onSkip = {},
            onSnooze = {}
        )

        assertTrue(overlayManager.strictModeFlow.value)
        assertEquals(9, overlayManager.snoozeMinutesFlow.value)
        assertEquals(AppThemeMode.LIGHT, overlayManager.appThemeFlow.value)
        assertEquals(12, overlayManager.remainingSecondsFlow.value)
    }

    @Test
    fun totalSecondsUpdatesWhileShowing() {
        ShadowSettings.setCanDrawOverlays(true)
        overlayManager.showBreakOverlay(remainingSeconds = 20, totalSeconds = 20, onSkip = {}, onSnooze = {})
        assertEquals(20, overlayManager.totalSecondsFlow.value)

        overlayManager.showBreakOverlay(remainingSeconds = 20, totalSeconds = 40, onSkip = {}, onSnooze = {})

        assertEquals(40, overlayManager.totalSecondsFlow.value)
        overlayManager.dismissOverlay()
    }

    @Test
    fun longBreakIdeaAndSuggestionUpdateWhileShowing() {
        ShadowSettings.setCanDrawOverlays(true)
        overlayManager.showBreakOverlay(remainingSeconds = 20, onSkip = {}, onSnooze = {})
        assertEquals(BreakKind.SHORT, overlayManager.kindFlow.value)
        assertEquals(null, overlayManager.ideaIdFlow.value)
        assertEquals(true, overlayManager.showSuggestionFlow.value)

        overlayManager.showBreakOverlay(
            remainingSeconds = 125,
            totalSeconds = 300,
            kind = BreakKind.LONG,
            ideaId = BreakIdeaId.LONG_LOOK_FAR,
            showSuggestion = false,
            onSkip = {},
            onSnooze = {}
        )

        assertTrue(overlayManager.kindFlow.value.isLong)
        assertEquals(BreakIdeaId.LONG_LOOK_FAR, overlayManager.ideaIdFlow.value)
        assertEquals(false, overlayManager.showSuggestionFlow.value)
        assertEquals(125, overlayManager.remainingSecondsFlow.value)
        assertEquals(300, overlayManager.totalSecondsFlow.value)
        overlayManager.dismissOverlay()
    }

    @Test
    fun addViewFailureDestroysLifecycle() {
        ShadowSettings.setCanDrawOverlays(true)
        val failing = mockk<WindowManager>(relaxed = true)
        val added = slot<View>()
        every { failing.addView(capture(added), any()) } throws RuntimeException("refused")
        overlayManager.windowManager = failing

        overlayManager.showBreakOverlay(remainingSeconds = 20, onSkip = {}, onSnooze = {})

        assertFalse(overlayManager.isShowing)
        assertEquals(
            Lifecycle.State.DESTROYED,
            added.captured.findViewTreeLifecycleOwner()!!.lifecycle.currentState
        )
    }
}
