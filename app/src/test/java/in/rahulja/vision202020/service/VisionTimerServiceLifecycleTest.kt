package `in`.rahulja.vision202020.service
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.VisionApplication
import `in`.rahulja.vision202020.data.preferences.DataStorePreferencesRepository
import `in`.rahulja.vision202020.data.preferences.dataStore
import `in`.rahulja.vision202020.data.session.DataStoreSessionStore
import `in`.rahulja.vision202020.data.session.sessionDataStore
import `in`.rahulja.vision202020.domain.port.NotificationChannels
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
class VisionTimerServiceLifecycleTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app: VisionApplication get() = context as VisionApplication
    private val store = DataStoreSessionStore(context.sessionDataStore)

    @Before
    fun setUp() {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 1)
        runBlocking { store.clear() }
        app.container.timerStateMutator.updateStatus(TimerStatus.Idle)
        ShadowSettings.setCanDrawOverlays(true)
    }

    private fun intent(action: String) = Intent(context, VisionTimerService::class.java).setAction(action)

    private fun notificationManager() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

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

    private fun lockKeyguard(locked: Boolean) {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        shadowOf(keyguard).setKeyguardLocked(locked)
    }

    @Test(timeout = 60_000)
    fun destroyWhileOverlayShowing_clearsShowingSynchronously() {
        lockKeyguard(true)
        runBlocking {
            DataStorePreferencesRepository(context.dataStore).updateEnforcementMode(EnforcementMode.BLOCKER_OVERLAY)
            store.save(
                SessionSnapshot(
                    status = TimerStatus.RestBreak(
                        remainingSeconds = 20,
                        totalSeconds = 20,
                        breakStartedTimestampMs = SystemClock.elapsedRealtime()
                    ),
                    isSessionActive = true,
                    bootCount = 1,
                    screenOffAtMs = 0L
                )
            )
        }
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        controller.create().startCommand(0, 1)
        assertTrue(
            "expected RestBreak, was ${app.container.timerStateStore.state.value}",
            awaitCondition { app.container.timerStateStore.state.value is TimerStatus.RestBreak }
        )
        shadowOf(Looper.getMainLooper()).idle()
        val service = controller.get()
        // Called directly: once the overlay's animation runs, idling the looper races the
        // Robolectric clock past the break (see VisionTimerServiceBreakDeliveryTest).
        lockKeyguard(false)
        service.onUserPresent()
        assertTrue(service.controller.overlay.isShowing)

        // Direct onDestroy(): ServiceController.destroy() idles the main looper, which spins
        // forever on the ticker/animation tasks reposted while the overlay and ticker run.
        // A screen-off broadcast is not used here: onScreenOff dismisses the overlay itself,
        // which would defeat the precondition. onDestroy cancels serviceScope first in both
        // the old and new code, so the ticker stops without any looper idle.
        service.onDestroy()

        // Assert before any looper idle: cleanup must be synchronous on return from onDestroy.
        assertFalse("overlay must be dismissed synchronously on destroy", service.controller.overlay.isShowing)
    }

    @Test(timeout = 60_000)
    fun destroyActiveService_resetsIdleAndCancelsNotifications() {
        runBlocking {
            store.save(
                SessionSnapshot(
                    status = TimerStatus.Working(
                        remainingSeconds = 600,
                        elapsedSeconds = 600,
                        totalSeconds = 1200,
                        pauseReason = PauseReason.NONE,
                        deadlineTimestampMs = SystemClock.elapsedRealtime() + 600_000L
                    ),
                    isSessionActive = true,
                    bootCount = 1,
                    screenOffAtMs = 0L
                )
            )
        }
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        controller.create().startCommand(0, 1)
        val service = controller.get()
        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Working })
        assertTrue(
            awaitCondition {
                shadowOf(notificationManager()).getNotification(NotificationChannels.TIMER_ID) != null
            }
        )

        // Stop the ticker first (onScreenOff stops it) so no looper idle can spin on its
        // reposted tasks, then call onDestroy() directly: ServiceController.destroy()'s
        // internal idle is what hangs with a live ticker. Assert before any post-destroy
        // idle: Idle reset and notification cancels must be synchronous on return.
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        service.onDestroy()

        assertTrue("timer status must reset to Idle on destroy", app.container.timerStateStore.state.value is TimerStatus.Idle)
        assertNull(shadowOf(notificationManager()).getNotification(NotificationChannels.TIMER_ID))
        assertNull(shadowOf(notificationManager()).getNotification(NotificationChannels.BREAK_ID))
    }

    @Test(timeout = 60_000)
    fun triggerBreakFromPausedWorkingCountsDownAndCompletes() {
        lockKeyguard(true)
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_START))
        controller.create().startCommand(0, 1)
        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Working })

        controller.withIntent(intent(VisionTimerService.ACTION_PAUSE)).startCommand(0, 2)
        assertTrue(
            awaitCondition { (app.container.timerStateStore.state.value as? TimerStatus.Working)?.pauseReason == PauseReason.MANUAL }
        )

        controller.withIntent(intent(VisionTimerService.ACTION_TRIGGER_BREAK)).startCommand(0, 3)
        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.RestBreak })
        val atTrigger = (app.container.timerStateStore.state.value as TimerStatus.RestBreak).remainingSeconds

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        val ticking = app.container.timerStateStore.state.value
        assertTrue("break must count down, was $ticking", ticking is TimerStatus.RestBreak && ticking.remainingSeconds < atTrigger)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        assertTrue(
            "break must complete to Working, was ${app.container.timerStateStore.state.value}",
            app.container.timerStateStore.state.value is TimerStatus.Working
        )
    }

    @Test(timeout = 60_000)
    fun nullIntentStickyRestartPostsForegroundImmediately() {
        notificationManager().cancel(NotificationChannels.TIMER_ID)
        val gate = CompletableDeferred<Unit>()
        val controller = Robolectric.buildService(VisionTimerService::class.java, Intent(context, VisionTimerService::class.java))
        val service = controller.get()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)

        // Restore is still gated open, so foreground state can only come from the immediate
        // startForeground call on the null-intent path (the Idle collector's plain notify
        // does not count as foreground).
        assertNotNull(
            "null-intent restart must post foreground immediately",
            shadowOf(service).lastForegroundNotification
        )
        assertEquals(
            NotificationChannels.TIMER_ID,
            shadowOf(service).lastForegroundNotificationId
        )

        gate.complete(Unit)
        assertTrue("nothing-to-resume restart must stop itself", awaitCondition { shadowOf(service).isStoppedBySelf })
    }

    @Test(timeout = 60_000)
    fun restoredRestBreakWithScreenOffDoesNotTick() {
        lockKeyguard(true)
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(powerManager).setIsInteractive(false)
        try {
            val now = SystemClock.elapsedRealtime()
            runBlocking {
                store.save(
                    SessionSnapshot(
                        status = TimerStatus.RestBreak(
                            remainingSeconds = 20,
                            totalSeconds = 20,
                            breakStartedTimestampMs = now
                        ),
                        isSessionActive = true,
                        bootCount = 1,
                        screenOffAtMs = now
                    )
                )
            }
            val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
            controller.create().startCommand(0, 1)
            assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.RestBreak })

            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))

            val status = app.container.timerStateStore.state.value as TimerStatus.RestBreak
            assertTrue("no ticking while screen off, remaining was ${status.remainingSeconds}", status.remainingSeconds == 20)
        } finally {
            shadowOf(powerManager).setIsInteractive(true)
        }
    }
}
