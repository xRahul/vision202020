package `in`.rahulja.vision202020.service
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.VisionApplication
import `in`.rahulja.vision202020.data.preferences.DataStorePreferencesRepository
import `in`.rahulja.vision202020.data.preferences.dataStore
import `in`.rahulja.vision202020.data.session.DataStoreSessionStore
import `in`.rahulja.vision202020.data.session.sessionDataStore
import `in`.rahulja.vision202020.domain.port.NotificationChannels
import `in`.rahulja.vision202020.domain.session.SessionWriteLane
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStateStore
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class VisionTimerServiceToggleTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app: VisionApplication get() = context as VisionApplication
    private val store = DataStoreSessionStore(context.sessionDataStore)

    @Before
    fun setUp() {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 1)
        runBlocking { store.clear() }
        // Reset timer state via service companion (delegates to TimerStateStore)
        app.container.timerStateMutator.updateStatus(TimerStatus.Idle)
    }

    private fun intent(action: String) = Intent(context, VisionTimerService::class.java).setAction(action)

    private fun awaitCondition(condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return true
            Thread.sleep(25)
        }
        return condition()
    }

    @Test
    fun toggleDuringRestoreActsOnRestoredSession() {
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
        val service = controller.get()
        // Hold the restore open so the toggle arrives while the engine is still Idle.
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(intent(VisionTimerService.ACTION_TOGGLE)).startCommand(0, 2)

        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("toggle must wait for restore", shadowOf(service).isStoppedBySelf)
        assertTrue(app.container.timerStateStore.state.value is TimerStatus.Idle)
        gate.complete(Unit)

        val paused = awaitCondition {
            (app.container.timerStateStore.state.value as? TimerStatus.Working)?.pauseReason == PauseReason.MANUAL
        }

        assertTrue("restored session should be paused, not restarted", paused)
        val working = app.container.timerStateStore.state.value as TimerStatus.Working
        assertTrue("must keep restored cycle, not a fresh one", working.remainingAtPauseMs in 1L..600_000L)
        assertFalse(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun toggleWithNoSnapshotStarts() {
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        val service = controller.get()
        // The toggle must land while restore is still loading, as on a cold tile tap.
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(intent(VisionTimerService.ACTION_TOGGLE)).startCommand(0, 2)
        gate.complete(Unit)

        val started = awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Working }

        assertTrue("toggle on empty store should start a session", started)
        assertEquals(PauseReason.NONE, (app.container.timerStateStore.state.value as TimerStatus.Working).pauseReason)
        assertFalse(shadowOf(service).isStoppedBySelf)
    }

    private fun pumpFor(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
    }

    @Test
    fun toggleQueuedBehindStopDoesNotStartSession() {
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        val service = controller.get()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(intent(VisionTimerService.ACTION_TOGGLE)).startCommand(0, 2)
        controller.withIntent(intent(VisionTimerService.ACTION_STOP)).startCommand(0, 3)
        gate.complete(Unit)

        pumpFor(500)

        assertTrue("a toggle queued before STOP must not start a session", app.container.timerStateStore.state.value is TimerStatus.Idle)
    }

    @Test
    fun strictCompleteDuringRestoreIsGatedByStoredPrefs() {
        runBlocking {
            DataStorePreferencesRepository(context.dataStore).updateStrictMode(true)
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
        val service = controller.get()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(intent(VisionTimerService.ACTION_COMPLETE_BREAK)).startCommand(0, 2)
        gate.complete(Unit)

        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.RestBreak })
        pumpFor(500)

        assertTrue("strict break must survive a non-UI complete", app.container.timerStateStore.state.value is TimerStatus.RestBreak)
        assertFalse(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun staleCompleteBreakDoesNotResetRestoredWorkingSession() {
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
        val service = controller.get()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        var breakEndedCalls = 0
        controller.create().startCommand(0, 1)
        service.controller.engine.onBreakCompleted = { breakEndedCalls++ }
        controller.withIntent(intent(VisionTimerService.ACTION_COMPLETE_BREAK)).startCommand(0, 2)
        gate.complete(Unit)

        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Working })
        pumpFor(500)

        val working = app.container.timerStateStore.state.value as TimerStatus.Working
        assertTrue("stale complete must keep the restored cycle", working.remainingSeconds <= 600)
        assertEquals("no break-ended alert for a session that is not on break", 0, breakEndedCalls)
    }

    @Test
    fun sendReturnsFalseWhenForegroundStartDenied() {
        val denied = mockk<Context>(relaxed = true)
        every { denied.packageName } returns context.packageName
        every { denied.startForegroundService(any()) } throws IllegalStateException("not allowed")

        assertFalse(VisionTimerService.toggle(denied))
        assertFalse(VisionTimerService.start(denied))
    }

    @Test
    fun sendReturnsTrueWhenStarted() {
        assertTrue(VisionTimerService.toggle(context))
    }

    /** Restores a live break with strict mode on and returns the running service. */
    private fun startStrictBreak(strict: Boolean = true): VisionTimerService {
        runBlocking {
            DataStorePreferencesRepository(context.dataStore).updateStrictMode(strict)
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
        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.RestBreak })
        // Restore applies the stored preferences after loading the snapshot.
        shadowOf(Looper.getMainLooper()).idle()
        activeController = controller
        return controller.get()
    }

    private var activeController: org.robolectric.android.controller.ServiceController<VisionTimerService>? = null

    private fun notificationManager() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun breakNotificationPosted() = shadowOf(notificationManager()).getNotification(NotificationChannels.BREAK_ID) != null

    @Test
    fun strictToggleDuringBreakDoesNotComplete() {
        startStrictBreak()
        notificationManager().cancel(NotificationChannels.BREAK_ID)

        activeController!!.withIntent(intent(VisionTimerService.ACTION_TOGGLE)).startCommand(0, 2)

        assertTrue("break notification must be re-posted", awaitCondition { breakNotificationPosted() })
        assertTrue(app.container.timerStateStore.state.value is TimerStatus.RestBreak)
    }

    @Test
    fun strictCompleteWithoutUiExtraIsIgnored() {
        startStrictBreak()
        notificationManager().cancel(NotificationChannels.BREAK_ID)

        activeController!!.withIntent(intent(VisionTimerService.ACTION_COMPLETE_BREAK)).startCommand(0, 2)

        assertTrue("break notification must be re-posted", awaitCondition { breakNotificationPosted() })
        assertTrue(app.container.timerStateStore.state.value is TimerStatus.RestBreak)
    }

    @Test
    fun strictCompleteWithUiExtraCompletes() {
        startStrictBreak()

        val completion = intent(VisionTimerService.ACTION_COMPLETE_BREAK)
            .putExtra(VisionTimerService.EXTRA_FROM_BREAK_UI, true)
        activeController!!.withIntent(completion).startCommand(0, 2)

        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Working })
    }

    @Test
    fun nonStrictCompleteWithoutUiExtraCompletes() {
        startStrictBreak(strict = false)

        activeController!!.withIntent(intent(VisionTimerService.ACTION_COMPLETE_BREAK)).startCommand(0, 2)

        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Working })
    }

    private fun saveRunningWorking() {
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
    }

    @Test
    fun queuedToggleThenStartDoesNotPauseNewSession() {
        saveRunningWorking()
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        val service = controller.get()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(intent(VisionTimerService.ACTION_TOGGLE)).startCommand(0, 2)
        controller.withIntent(intent(VisionTimerService.ACTION_START)).startCommand(0, 3)
        gate.complete(Unit)
        pumpFor(500)

        val working = app.container.timerStateStore.state.value as? TimerStatus.Working
        assertTrue(
            "queued toggle must not pause the START session, was $working",
            working != null && working.pauseReason == PauseReason.NONE
        )
        assertTrue("START session is fresh, not the restored 600s cycle", working!!.remainingSeconds > 600)
    }

    @Test
    fun queuedPauseThenStartDoesNotPauseNewSession() {
        saveRunningWorking()
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        val service = controller.get()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(intent(VisionTimerService.ACTION_PAUSE)).startCommand(0, 2)
        controller.withIntent(intent(VisionTimerService.ACTION_START)).startCommand(0, 3)
        gate.complete(Unit)
        pumpFor(500)

        val working = app.container.timerStateStore.state.value as? TimerStatus.Working
        assertTrue(
            "queued pause must not apply to the START session, was $working",
            working != null && working.pauseReason == PauseReason.NONE
        )
        assertTrue("START session is fresh, not the restored 600s cycle", working!!.remainingSeconds > 600)
        assertFalse(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun stopThenInterveningRestoreQueuedToggleDoesNotStartSession() {
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        val service = controller.get()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(intent(VisionTimerService.ACTION_TOGGLE)).startCommand(0, 2)
        controller.withIntent(intent(VisionTimerService.ACTION_STOP)).startCommand(0, 3)
        controller.withIntent(intent(VisionTimerService.ACTION_RESTORE)).startCommand(0, 4)
        gate.complete(Unit)
        pumpFor(500)

        assertTrue(
            "toggle queued before STOP must not start after an intervening RESTORE",
            app.container.timerStateStore.state.value is TimerStatus.Idle
        )
    }

    @Test
    fun stopAwaitsLaneClearBeforeStopSelf() {
        saveRunningWorking()
        val controller = Robolectric.buildService(VisionTimerService::class.java, intent(VisionTimerService.ACTION_RESTORE))
        val service = controller.get()
        controller.create().startCommand(0, 1)
        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Working })

        // Occupy the single session-write lane so the STOP clear cannot complete.
        val laneStarted = CompletableDeferred<Unit>()
        val laneGate = CompletableDeferred<Unit>()
        val laneJob = CoroutineScope(SessionWriteLane.dispatcher).launch {
            laneStarted.complete(Unit)
            laneGate.await()
        }
        try {
            runBlocking { laneStarted.await() }
            controller.withIntent(intent(VisionTimerService.ACTION_STOP)).startCommand(0, 2)
            // Real sleep only, no looper idle: idling would advance the virtual clock past the
            // 2s clear timeout and fire it spuriously. Old code stopped synchronously, so this
            // still distinguishes fire-and-forget from awaited clear.
            Thread.sleep(500)
            assertFalse("STOP must await the lane clear before stopSelf", shadowOf(service).isStoppedBySelf)
        } finally {
            laneGate.complete(Unit)
        }
        runBlocking { laneJob.join() }

        assertTrue("STOP must stop itself once the clear lands", awaitCondition { shadowOf(service).isStoppedBySelf })
        assertFalse(
            "store must already be cleared when stopped",
            runBlocking { store.load(currentBootCount = 1, nowElapsedMs = 0L) } != null
        )
    }
}
