package `in`.rahulja.vision202020.service

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.VisionApplication
import `in`.rahulja.vision202020.data.session.DataStoreSessionStore
import `in`.rahulja.vision202020.data.session.sessionDataStore
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class VisionTimerServicePersistenceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app: VisionApplication get() = context as VisionApplication
    private val store = DataStoreSessionStore(context.sessionDataStore)

    @Before
    fun setUp() {
        // Robolectric's clock starts near zero; a screen-off time of 0 would read as "screen on"
        // (see VisionTimerServiceRestoreTest). Advance before any snapshot timestamps are taken.
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 1)
        runBlocking { store.clear() }
        app.container.timerStateMutator.updateStatus(TimerStatus.Idle)
        ShadowSettings.setCanDrawOverlays(true)
    }

    private fun intent(action: String) = Intent(context, VisionTimerService::class.java).setAction(action)

    /** DataStore I/O runs off the main thread, so pump the looper until the condition holds. */
    private fun awaitCondition(condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return true
            Thread.sleep(25)
        }
        return condition()
    }

    private fun loadedSnapshot(): SessionSnapshot? =
        runBlocking { store.load(currentBootCount = 1, nowElapsedMs = SystemClock.elapsedRealtime()) }

    private fun lockKeyguard(locked: Boolean) {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        shadowOf(keyguard).setKeyguardLocked(locked)
    }

    private fun startRestored(status: TimerStatus, restored: (TimerStatus) -> Boolean) {
        runBlocking {
            store.save(
                SessionSnapshot(
                    status = status,
                    isSessionActive = true,
                    bootCount = 1,
                    screenOffAtMs = 0L
                )
            )
        }
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        controller.create().startCommand(0, 1)
        assertTrue(
            "expected restored state, was ${app.container.timerStateStore.state.value}",
            awaitCondition { restored(app.container.timerStateStore.state.value) }
        )
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("service must stay alive for the restored session", shadowOf(controller.get()).isStoppedBySelf)
    }

    private fun startRestoredRestBreak() {
        // Locked keyguard: RestBreak delivery goes to the notification, not the overlay.
        lockKeyguard(true)
        startRestored(
            TimerStatus.RestBreak(
                remainingSeconds = 20,
                totalSeconds = 20,
                breakStartedTimestampMs = SystemClock.elapsedRealtime()
            )
        ) { it is TimerStatus.RestBreak }
    }

    @Test(timeout = 60_000)
    fun restBreakScreenOff_persistsScreenOffTimestamp() {
        startRestoredRestBreak()

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))

        assertTrue(
            "screen-off time must persist for RestBreak: ${loadedSnapshot()}",
            awaitCondition {
                loadedSnapshot()?.let { it.screenOffAtMs > 0L && it.status is TimerStatus.RestBreak } == true
            }
        )
        val loaded = loadedSnapshot()
        assertNotNull(loaded)
        assertTrue("screenOffAtMs must be persisted, was ${loaded!!.screenOffAtMs}", loaded.screenOffAtMs > 0L)
        assertTrue(loaded.status is TimerStatus.RestBreak)
    }

    @Test(timeout = 60_000)
    fun snoozedScreenOff_persistsScreenOffTimestamp() {
        startRestored(
            TimerStatus.Snoozed(
                remainingSeconds = 300,
                totalSeconds = 300,
                deadlineTimestampMs = SystemClock.elapsedRealtime() + 300_000L
            )
        ) { it is TimerStatus.Snoozed }

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))

        assertTrue(
            "screen-off time must persist for Snoozed: ${loadedSnapshot()}",
            awaitCondition {
                loadedSnapshot()?.let { it.screenOffAtMs > 0L && it.status is TimerStatus.Snoozed } == true
            }
        )
        val loaded = loadedSnapshot()
        assertNotNull(loaded)
        assertTrue("screenOffAtMs must be persisted, was ${loaded!!.screenOffAtMs}", loaded.screenOffAtMs > 0L)
        assertTrue(loaded.status is TimerStatus.Snoozed)
    }

    @Test(timeout = 60_000)
    fun manualPauseScreenOff_persistsScreenOffTimestamp() {
        startRestored(
            TimerStatus.Working(
                remainingSeconds = 600,
                elapsedSeconds = 600,
                totalSeconds = 1200,
                pauseReason = PauseReason.MANUAL,
                remainingAtPauseMs = 600_000L
            )
        ) { (it as? TimerStatus.Working)?.pauseReason == PauseReason.MANUAL }

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))

        assertTrue(
            "screen-off time must persist for a manually paused Working: ${loadedSnapshot()}",
            awaitCondition {
                val snapshot = loadedSnapshot()
                val status = snapshot?.status as? TimerStatus.Working
                snapshot != null && snapshot.screenOffAtMs > 0L && status?.pauseReason == PauseReason.MANUAL
            }
        )
        val loaded = loadedSnapshot()
        assertNotNull(loaded)
        assertTrue("screenOffAtMs must be persisted, was ${loaded!!.screenOffAtMs}", loaded.screenOffAtMs > 0L)
        assertTrue(
            "pause reason must stay MANUAL, was ${(loaded.status as? TimerStatus.Working)?.pauseReason}",
            (loaded.status as? TimerStatus.Working)?.pauseReason == PauseReason.MANUAL
        )
    }

    @Test(timeout = 60_000)
    fun restBreakScreenOn_persistsClearedTimestamp() {
        startRestoredRestBreak()

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        // Establish that the screen-off time really landed before checking that screen-on clears it;
        // otherwise a persisted 0 (screen-off never saved) would pass vacuously.
        assertTrue(
            "screen-off time must persist before screen-on: ${loadedSnapshot()}",
            awaitCondition { loadedSnapshot()?.screenOffAtMs?.let { it > 0L } == true }
        )

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))

        assertTrue(
            "cleared screen-off time must persist for RestBreak: ${loadedSnapshot()}",
            awaitCondition {
                loadedSnapshot()?.let { it.screenOffAtMs == 0L && it.status is TimerStatus.RestBreak } == true
            }
        )
        val loaded = loadedSnapshot()
        assertNotNull(loaded)
        assertTrue("screenOffAtMs must be cleared, was ${loaded!!.screenOffAtMs}", loaded.screenOffAtMs == 0L)
        assertTrue(loaded.status is TimerStatus.RestBreak)
    }
}
