package `in`.rahulja.vision202020.service

import `in`.rahulja.vision202020.domain.port.BreakOverlay
import `in`.rahulja.vision202020.domain.port.KeyguardState
import `in`.rahulja.vision202020.domain.port.ScreenStateSource
import `in`.rahulja.vision202020.domain.port.SessionRepository
import `in`.rahulja.vision202020.domain.port.SoundPlayer
import `in`.rahulja.vision202020.domain.port.TimerNotifications
import `in`.rahulja.vision202020.domain.port.TimerServiceActions
import `in`.rahulja.vision202020.domain.port.TimerServiceHost
import `in`.rahulja.vision202020.domain.port.VibrationPlayer
import `in`.rahulja.vision202020.domain.port.WidgetUpdater
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerSessionControllerTest {

    private class Fixture(scope: TestScope, initialPrefs: UserPreferences = UserPreferences(strictMode = true)) {
        var nowMs: Long = 0L
        val engine = VisionTimerEngine(initialPrefs, timeProvider = { nowMs })
        val preferencesRepository = mockk<PreferencesRepository>(relaxed = true)
        val preferencesFlow = MutableStateFlow(initialPrefs)
        val sessionStore = mockk<SessionRepository>(relaxed = true)
        val host = mockk<TimerServiceHost>(relaxed = true)
        val screenStateSource = mockk<ScreenStateSource>(relaxed = true)
        val notifications = mockk<TimerNotifications>(relaxed = true)
        val overlay = mockk<BreakOverlay>(relaxed = true)
        val keyguard = mockk<KeyguardState>(relaxed = true)
        val soundPlayer = mockk<SoundPlayer>(relaxed = true)
        val vibrationPlayer = mockk<VibrationPlayer>(relaxed = true)
        val widgetUpdater = mockk<WidgetUpdater>(relaxed = true)
        val stateStore = TimerStateStoreImpl()
        val warnings = mutableListOf<String>()
        val serviceScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scope.testScheduler))
        val applicationScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scope.testScheduler))
        val controller: TimerSessionController

        init {
            every { preferencesRepository.preferencesFlow } returns preferencesFlow
            every { host.isScreenInteractive } returns true
            every { host.startForeground(any(), any(), any()) } returns true
            every { keyguard.isKeyguardLocked } returns false
            coEvery { sessionStore.load(any(), any()) } returns null
            coEvery { sessionStore.save(any()) } returns Unit
            coEvery { sessionStore.clear() } returns Unit
            coEvery { widgetUpdater.update() } returns Unit

            val ticker = TickerController(serviceScope, engine)
            val snapshotWriter = SnapshotWriter(
                engine = engine,
                sessionStore = sessionStore,
                applicationScope = applicationScope,
                bootCountProvider = { 1 },
                writeDispatcher = StandardTestDispatcher(scope.testScheduler)
            )
            val restorer = SessionRestorer(
                sessionStore = sessionStore,
                preferencesRepository = preferencesRepository,
                bootCountProvider = { 1 },
                elapsedRealtimeProvider = { nowMs }
            )
            var controllerRef: TimerSessionController? = null
            val delivery = BreakDeliveryCoordinator(
                notifications = notifications,
                overlay = overlay,
                keyguardState = keyguard,
                soundPlayer = soundPlayer,
                vibrationPlayer = vibrationPlayer,
                widgetUpdater = widgetUpdater,
                engine = engine,
                ticker = ticker,
                applicationScope = applicationScope,
                currentPrefs = { controllerRef!!.currentPrefs },
                sessionStopped = { controllerRef!!.sessionStopped },
                completeBreakFromUi = { controllerRef!!.completeBreakFromUiForDelivery() },
                uptimeMs = { nowMs }
            )
            controller = TimerSessionController(
                engine = engine,
                preferencesRepository = preferencesRepository,
                delivery = delivery,
                ticker = ticker,
                snapshotWriter = snapshotWriter,
                restorer = restorer,
                host = host,
                screenStateSource = screenStateSource,
                timerStateMutator = stateStore,
                soundPlayer = soundPlayer,
                vibrationPlayer = vibrationPlayer,
                serviceScope = serviceScope,
                logWarning = { message, _ -> warnings += message }
            )
            controllerRef = controller
        }

        fun cleanup() {
            serviceScope.cancel()
            applicationScope.cancel()
        }
    }

    @Test
    fun foregroundStartDenialStopsServiceAndReturnsNotSticky() = runTest {
        val fixture = Fixture(this)
        try {
            every { fixture.host.startForeground(any(), any(), any()) } returns false

            val result = fixture.controller.handleCommand(TimerServiceActions.START)

            assertEquals(ServiceCommandResult.START_NOT_STICKY, result)
            verify(exactly = 1) { fixture.host.stopSelf() }
            assertFalse(fixture.engine.isSessionActive)
        } finally {
            fixture.cleanup()
        }
    }

    @Test
    fun restoreTimeoutStopsService() = runTest {
        val fixture = Fixture(this)
        try {
            coEvery { fixture.sessionStore.load(any(), any()) } coAnswers { awaitCancellation() }
            fixture.controller.start()
            testScheduler.runCurrent()

            testScheduler.advanceTimeBy(3_999)
            testScheduler.runCurrent()
            verify(exactly = 0) { fixture.host.stopSelf() }

            testScheduler.advanceTimeBy(1)
            testScheduler.runCurrent()
            verify(exactly = 1) { fixture.host.stopForeground() }
            verify(exactly = 1) { fixture.host.stopSelf() }
        } finally {
            fixture.cleanup()
        }
    }

    @Test
    fun explicitStartSupersedesPendingRestore() = runTest {
        val fixture = Fixture(this)
        try {
            coEvery { fixture.sessionStore.load(any(), any()) } returns SessionSnapshot(
                status = TimerStatus.Working(
                    remainingSeconds = 10,
                    elapsedSeconds = 1190,
                    totalSeconds = 1200,
                    pauseReason = PauseReason.MANUAL
                ),
                isSessionActive = true,
                bootCount = 1,
                screenOffAtMs = 0L
            )
            val gate = CompletableDeferred<Unit>()
            fixture.controller.beforeRestoreLoad = { gate.await() }
            fixture.controller.start()
            testScheduler.runCurrent()

            val result = fixture.controller.handleCommand(TimerServiceActions.START)
            assertEquals(ServiceCommandResult.START_STICKY, result)
            gate.complete(Unit)
            testScheduler.runCurrent()

            val status = fixture.engine.state.value
            assertTrue(status is TimerStatus.Working)
            assertEquals(1200, (status as TimerStatus.Working).remainingSeconds)
            assertEquals(PauseReason.NONE, status.pauseReason)
        } finally {
            fixture.cleanup()
        }
    }

    @Test
    fun toggleQueuedBehindRestoreStartsFreshSession() = runTest {
        val fixture = Fixture(this)
        try {
            val gate = CompletableDeferred<Unit>()
            fixture.controller.beforeRestoreLoad = { gate.await() }
            fixture.controller.start()
            testScheduler.runCurrent()

            val result = fixture.controller.handleCommand(TimerServiceActions.TOGGLE)
            assertEquals(ServiceCommandResult.START_STICKY, result)
            gate.complete(Unit)
            testScheduler.runCurrent()

            assertTrue(fixture.engine.state.value is TimerStatus.Working)
            verify(exactly = 0) { fixture.host.stopSelf() }
        } finally {
            fixture.cleanup()
        }
    }

    @Test
    fun stopClearLaneIsBoundedByTimeout() = runTest {
        val fixture = Fixture(this)
        try {
            coEvery { fixture.sessionStore.load(any(), any()) } returns SessionSnapshot(
                status = TimerStatus.Working(
                    remainingSeconds = 600,
                    elapsedSeconds = 600,
                    totalSeconds = 1200,
                    pauseReason = PauseReason.NONE,
                    deadlineTimestampMs = 600_000L
                ),
                isSessionActive = true,
                bootCount = 1,
                screenOffAtMs = 0L
            )
            fixture.controller.start()
            testScheduler.runCurrent()
            fixture.controller.handleCommand(TimerServiceActions.START)
            testScheduler.runCurrent()
            assertTrue(fixture.engine.isSessionActive)

            coEvery { fixture.sessionStore.clear() } coAnswers { awaitCancellation() }
            fixture.controller.handleCommand(TimerServiceActions.STOP)
            testScheduler.runCurrent()
            verify(exactly = 0) { fixture.host.stopSelf() }

            testScheduler.advanceTimeBy(TimerSessionController.STOP_CLEAR_TIMEOUT_MS - 1)
            testScheduler.runCurrent()
            verify(exactly = 0) { fixture.host.stopSelf() }

            testScheduler.advanceTimeBy(1)
            testScheduler.runCurrent()
            verify(exactly = 1) { fixture.host.stopForeground() }
            verify(exactly = 1) { fixture.host.stopSelf() }
            assertTrue(fixture.stateStore.state.value is TimerStatus.Idle)
            assertTrue(
                "clear timeout must be logged",
                fixture.warnings.any { it.contains("snapshot clear") }
            )
        } finally {
            fixture.cleanup()
        }
    }
}
