package `in`.rahulja.vision202020.service

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.VisionApplication
import `in`.rahulja.vision202020.data.session.DataStoreSessionStore
import `in`.rahulja.vision202020.data.session.sessionDataStore
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class VisionTimerServiceRestoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app: VisionApplication get() = context as VisionApplication
    private val store = DataStoreSessionStore(context.sessionDataStore)

    @Before
    fun setUp() {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 1)
        runBlocking { store.clear() }
        app.container.timerStateMutator.updateStatus(TimerStatus.Idle)
    }

    private fun restoreIntent() = Intent(context, VisionTimerService::class.java)
        .setAction(VisionTimerService.ACTION_RESTORE)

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

    @Test
    fun restoreActionResumesSavedSession() {
        runBlocking {
            store.save(
                SessionSnapshot(
                    status = TimerStatus.Working(
                        remainingSeconds = 600,
                        elapsedSeconds = 600,
                        totalSeconds = 1200,
                        pauseReason = PauseReason.MANUAL,
                        remainingAtPauseMs = 600_000L
                    ),
                    isSessionActive = true,
                    bootCount = 1,
                    screenOffAtMs = 0L
                )
            )
        }
        val controller = Robolectric.buildService(VisionTimerService::class.java, restoreIntent())
        val service = controller.get()
        // Hold the restore open: the service must stay alive while the engine is still Idle.
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)

        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("RESTORE must not stop the service before restore finishes", shadowOf(service).isStoppedBySelf)
        gate.complete(Unit)
        val restored = awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Working }

        assertTrue("session should be restored", restored)
        assertFalse(shadowOf(service).isStoppedBySelf)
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
                        deadlineTimestampMs = android.os.SystemClock.elapsedRealtime() + 600_000L
                    ),
                    isSessionActive = true,
                    bootCount = 1,
                    screenOffAtMs = 0L
                )
            )
        }
    }

    private fun command(action: String) = Intent(context, VisionTimerService::class.java).setAction(action)

    @Test
    fun stopDuringRestoreClearsStaleSnapshot() {
        saveRunningWorking()
        val controller = Robolectric.buildService(VisionTimerService::class.java, restoreIntent())
        val service = controller.get()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(command(VisionTimerService.ACTION_STOP)).startCommand(0, 2)
        gate.complete(Unit)

        val cleared = awaitCondition { runBlocking { store.load(currentBootCount = 1, nowElapsedMs = 0L) } == null }

        assertTrue("explicit STOP must drop the saved session", cleared)
    }

    @Test
    fun startDuringRestorePreferences_survivesRestore() {
        saveRunningWorking()
        val controller = Robolectric.buildService(VisionTimerService::class.java, restoreIntent())
        val service = controller.get()
        val reached = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestorePreferences = {
            reached.complete(Unit)
            gate.await()
        }
        controller.create().startCommand(0, 1)
        assertTrue("restore should reach the preference gate", awaitCondition { reached.isCompleted })

        controller.withIntent(command(VisionTimerService.ACTION_START)).startCommand(0, 2)
        gate.complete(Unit)

        val survived = awaitCondition {
            service.restoreJob?.isActive == false &&
                (app.container.timerStateStore.state.value as? TimerStatus.Working)?.let {
                    it.elapsedSeconds < 60 && it.remainingSeconds > 1000
                } == true
        }

        assertTrue("explicit START must survive restore: ${app.container.timerStateStore.state.value}", survived)
        assertFalse(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun stopDuringRestorePreferences_staysStopped() {
        saveRunningWorking()
        val controller = Robolectric.buildService(VisionTimerService::class.java, restoreIntent())
        val service = controller.get()
        val reached = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestorePreferences = {
            reached.complete(Unit)
            gate.await()
        }
        controller.create().startCommand(0, 1)
        assertTrue("restore should reach the preference gate", awaitCondition { reached.isCompleted })

        controller.withIntent(command(VisionTimerService.ACTION_STOP)).startCommand(0, 2)
        gate.complete(Unit)

        val stayedStopped = awaitCondition {
            service.restoreJob?.isActive == false &&
                app.container.timerStateStore.state.value is TimerStatus.Idle &&
                runBlocking { store.load(currentBootCount = 1, nowElapsedMs = 0L) } == null
        }

        assertTrue("explicit STOP must stay stopped: ${app.container.timerStateStore.state.value}", stayedStopped)
    }

    @Test
    fun pauseDuringRestoreAppliesToRestoredSession() {
        saveRunningWorking()
        val controller = Robolectric.buildService(VisionTimerService::class.java, restoreIntent())
        val service = controller.get()
        val gate = CompletableDeferred<Unit>()
        service.beforeRestoreLoad = { gate.await() }
        controller.create().startCommand(0, 1)
        controller.withIntent(command(VisionTimerService.ACTION_PAUSE)).startCommand(0, 2)
        gate.complete(Unit)

        val paused = awaitCondition {
            (app.container.timerStateStore.state.value as? TimerStatus.Working)?.pauseReason == PauseReason.MANUAL
        }

        assertTrue("PAUSE must apply to the restored session", paused)
        assertFalse(shadowOf(service).isStoppedBySelf)
        assertTrue(runBlocking { store.load(currentBootCount = 1, nowElapsedMs = 0L) } != null)
    }

    @Test
    fun pauseWithNothingToRestoreStopsTheService() {
        val controller = Robolectric.buildService(VisionTimerService::class.java, command(VisionTimerService.ACTION_PAUSE))
        val service = controller.create().startCommand(0, 1).get()

        assertTrue("service should stop itself", awaitCondition { shadowOf(service).isStoppedBySelf })
    }

    @Test
    fun restoredRestBreakWithStaleScreenOffTimeCompletesToRunningWork() {
        // Robolectric's clock starts near zero; a screen-off time of 0 or less would read as "screen on".
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(10))
        runBlocking {
            store.save(
                SessionSnapshot(
                    status = TimerStatus.RestBreak(
                        remainingSeconds = 20,
                        totalSeconds = 20,
                        breakStartedTimestampMs = android.os.SystemClock.elapsedRealtime()
                    ),
                    isSessionActive = true,
                    bootCount = 1,
                    screenOffAtMs = android.os.SystemClock.elapsedRealtime() - 1_000L
                )
            )
        }
        val controller = Robolectric.buildService(VisionTimerService::class.java, restoreIntent())
        val service = controller.create().startCommand(0, 1).get()
        assertTrue(awaitCondition { app.container.timerStateStore.state.value is TimerStatus.RestBreak })

        controller.withIntent(command(VisionTimerService.ACTION_COMPLETE_BREAK)).startCommand(0, 2)
        val running = awaitCondition {
            (app.container.timerStateStore.state.value as? TimerStatus.Working)?.pauseReason == PauseReason.NONE
        }

        assertTrue("break end must not pause for a screen that is on: ${app.container.timerStateStore.state.value}", running)
        assertFalse(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun restoreWithNothingToResumeStopsService() {
        val controller = Robolectric.buildService(VisionTimerService::class.java, restoreIntent())
        val service = controller.create().startCommand(0, 1).get()

        val idle = awaitCondition { app.container.timerStateStore.state.value is TimerStatus.Idle }
        val stopped = awaitCondition { shadowOf(service).isStoppedBySelf }

        assertTrue("service should transition to Idle", idle)
        assertTrue("service should stop itself when nothing to resume", stopped)
    }
}
