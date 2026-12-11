package `in`.rahulja.vision202020.service

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.data.EnforcementMode
import `in`.rahulja.vision202020.data.PreferencesRepositoryImpl
import `in`.rahulja.vision202020.data.SessionStore
import `in`.rahulja.vision202020.data.dataStore
import `in`.rahulja.vision202020.data.sessionDataStore
import `in`.rahulja.vision202020.domain.PauseReason
import `in`.rahulja.vision202020.domain.SessionSnapshot
import `in`.rahulja.vision202020.domain.TimerStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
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
    private val store = SessionStore(context.sessionDataStore)

    @Before
    fun setUp() {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 1)
        runBlocking { store.clear() }
        VisionTimerService.setTimerStateForTest(TimerStatus.Idle)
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
            PreferencesRepositoryImpl(context.dataStore).updateEnforcementMode(EnforcementMode.BLOCKER_OVERLAY)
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
            "expected RestBreak, was ${VisionTimerService.timerStatus.value}",
            awaitCondition { VisionTimerService.timerStatus.value is TimerStatus.RestBreak }
        )
        shadowOf(Looper.getMainLooper()).idle()
        val service = controller.get()
        // Called directly: once the overlay's animation runs, idling the looper races the
        // Robolectric clock past the break (see VisionTimerServiceBreakDeliveryTest).
        lockKeyguard(false)
        service.onUserPresent()
        assertTrue(service.overlayManager.isShowing)

        // Direct onDestroy(): ServiceController.destroy() idles the main looper, which spins
        // forever on the ticker/animation tasks reposted while the overlay and ticker run.
        // A screen-off broadcast is not used here: onScreenOff dismisses the overlay itself,
        // which would defeat the precondition. onDestroy cancels serviceScope first in both
        // the old and new code, so the ticker stops without any looper idle.
        service.onDestroy()

        // Assert before any looper idle: cleanup must be synchronous on return from onDestroy.
        assertFalse("overlay must be dismissed synchronously on destroy", service.overlayManager.isShowing)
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
        assertTrue(awaitCondition { VisionTimerService.timerStatus.value is TimerStatus.Working })
        assertTrue(
            awaitCondition {
                shadowOf(notificationManager()).getNotification(NotificationHelper.NOTIFICATION_ID_TIMER) != null
            }
        )

        // Stop the ticker first (onScreenOff stops it) so no looper idle can spin on its
        // reposted tasks, then call onDestroy() directly: ServiceController.destroy()'s
        // internal idle is what hangs with a live ticker. Assert before any post-destroy
        // idle: Idle reset and notification cancels must be synchronous on return.
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        service.onDestroy()

        assertTrue("timer status must reset to Idle on destroy", VisionTimerService.timerStatus.value is TimerStatus.Idle)
        assertNull(shadowOf(notificationManager()).getNotification(NotificationHelper.NOTIFICATION_ID_TIMER))
        assertNull(shadowOf(notificationManager()).getNotification(NotificationHelper.NOTIFICATION_ID_BREAK))
    }
}
