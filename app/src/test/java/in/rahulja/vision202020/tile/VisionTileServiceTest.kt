package `in`.rahulja.vision202020.tile
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.VisionApplication
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.ui.breakui.BreakActivity
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class VisionTileServiceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app: VisionApplication get() = context as VisionApplication

    @Test
    fun testTileStateMappingForIdle() {
        val (state, subtitle) = VisionTileService.mapStatusToTileState(context, TimerStatus.Idle)
        assertEquals(Tile.STATE_INACTIVE, state)
        assertEquals("Tap to start", subtitle)
    }

    @Test
    fun testTileStateMappingForWorking() {
        val status = TimerStatus.Working(
            remainingSeconds = 1195,
            elapsedSeconds = 5,
            totalSeconds = 1200,
            pauseReason = PauseReason.NONE
        )
        val (state, subtitle) = VisionTileService.mapStatusToTileState(context, status)
        assertEquals(Tile.STATE_ACTIVE, state)
        assertEquals("19:55 left", subtitle)
    }

    @Test
    fun testTileStateMappingForPaused() {
        val status = TimerStatus.Working(
            remainingSeconds = 600,
            elapsedSeconds = 600,
            totalSeconds = 1200,
            pauseReason = PauseReason.MANUAL
        )
        val (state, subtitle) = VisionTileService.mapStatusToTileState(context, status)
        assertEquals(Tile.STATE_INACTIVE, state)
        assertEquals("Paused (10:00)", subtitle)
    }

    @Test
    fun testTileStateMappingForSnoozed() {
        val status = TimerStatus.Snoozed(
            remainingSeconds = 240,
            totalSeconds = 300,
            deadlineTimestampMs = 1000L
        )
        val (state, subtitle) = VisionTileService.mapStatusToTileState(context, status)
        assertEquals(Tile.STATE_ACTIVE, state)
        assertEquals("Snoozed (04:00)", subtitle)
    }

    @Test
    fun snoozedIsActive() {
        val status = TimerStatus.Snoozed(remainingSeconds = 240, totalSeconds = 300, deadlineTimestampMs = 1000L)
        assertEquals(Tile.STATE_ACTIVE, VisionTileService.mapStatusToTileState(context, status).first)
    }

    @Test
    @Config(sdk = [30])
    fun tileSetsStateDescriptionOnApi30() {
        val tile = Robolectric.setupService(VisionTileService::class.java)
        val fake = mockk<Tile>(relaxed = true)

        tile.applyStatus(fake, TimerStatus.Idle)

        verify { fake.stateDescription = "Tap to start" }
        verify { fake.updateTile() }
    }

    @Test
    fun testTileStateMappingForBreak() {
        val status = TimerStatus.RestBreak(
            remainingSeconds = 18,
            totalSeconds = 20,
            breakStartedTimestampMs = 1000L
        )
        val (state, subtitle) = VisionTileService.mapStatusToTileState(context, status)
        assertEquals(Tile.STATE_ACTIVE, state)
        assertEquals("Rest: 18s", subtitle)
    }

    @Test
    fun testTileStateMappingForLongBreak() {
        val status = TimerStatus.RestBreak(
            remainingSeconds = 125,
            totalSeconds = 300,
            breakStartedTimestampMs = 1000L,
            kind = BreakKind.LONG
        )
        val (state, subtitle) = VisionTileService.mapStatusToTileState(context, status)
        assertEquals(Tile.STATE_ACTIVE, state)
        assertEquals("Long break: 02:05", subtitle)
    }

    private class TestableTileService : VisionTileService() {
        var shouldLock = false
        var runUnlockedCallback: ((Runnable) -> Unit)? = null
        var launchActivityCallback: ((Intent) -> Unit)? = null

        override fun isDeviceLockedInternal(): Boolean = shouldLock

        override fun runUnlockedInternal(action: Runnable) {
            runUnlockedCallback?.invoke(action) ?: action.run()
        }

        override fun launchActivityInternal(intent: Intent) {
            launchActivityCallback?.invoke(intent) ?: super.launchActivityInternal(intent)
        }
    }

    private fun strictBreakTile(locked: Boolean): Triple<TestableTileService, MutableList<Intent>, MutableList<Boolean>> {
        val controller = Robolectric.buildService(TestableTileService::class.java)
        val tile = controller.create().startCommand(0, 1).get()
        app.container.timerStateMutator.updateStatus(
            TimerStatus.RestBreak(remainingSeconds = 15, totalSeconds = 20, breakStartedTimestampMs = 1000L)
        )
        val launched = mutableListOf<Intent>()
        val unlocked = mutableListOf<Boolean>()
        tile.strictMode = true
        tile.shouldLock = locked
        tile.runUnlockedCallback = { action ->
            unlocked.add(true)
            action.run()
        }
        tile.launchActivityCallback = { launched.add(it) }
        return Triple(tile, launched, unlocked)
    }

    @Test
    fun strictBreakClickOpensBreakActivity() {
        val (tile, launched, unlocked) = strictBreakTile(locked = false)

        tile.onClick()

        assertEquals(1, launched.size)
        assertEquals(BreakActivity::class.java.name, launched[0].component?.className)
        assertTrue("unlock must not be requested when unlocked", unlocked.isEmpty())
        app.container.timerStateMutator.updateStatus(TimerStatus.Idle)
    }

    @Test
    fun strictBreakClickWhenLockedUnlocksFirst() {
        val (tile, launched, unlocked) = strictBreakTile(locked = true)

        tile.onClick()

        assertEquals(1, unlocked.size)
        assertNotNull(launched.singleOrNull())
        app.container.timerStateMutator.updateStatus(TimerStatus.Idle)
    }

    @Test
    fun nonStrictBreakClickDoesNotOpenBreakActivity() {
        val (tile, launched, _) = strictBreakTile(locked = false)
        tile.strictMode = false

        tile.onClick()

        assertFalse(launched.any { it.component?.className == BreakActivity::class.java.name })
        app.container.timerStateMutator.updateStatus(TimerStatus.Idle)
    }
}
