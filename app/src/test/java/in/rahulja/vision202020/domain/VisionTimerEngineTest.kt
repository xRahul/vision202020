package `in`.rahulja.vision202020.domain
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaCatalog
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import `in`.rahulja.vision202020.domain.timer.sessionKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeTimeSource(var currentMillis: Long = 1000000L) {
    fun advanceSeconds(seconds: Int) {
        currentMillis += seconds * 1000L
    }
    fun advanceMinutes(minutes: Int) {
        currentMillis += minutes * 60 * 1000L
    }
}

class VisionTimerEngineTest {

    private lateinit var fakeTime: FakeTimeSource
    private lateinit var defaultPrefs: UserPreferences

    @Before
    fun setup() {
        fakeTime = FakeTimeSource()
        defaultPrefs = UserPreferences(
            workDurationMinutes = 20,
            restDurationSeconds = 20,
            naturalBreakMinutes = 5,
            enforcementMode = EnforcementMode.BLOCKER_OVERLAY
        )
    }

    @Test
    fun testInitialStateIsIdle() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        assertEquals(TimerStatus.Idle, engine.state.value)
        assertFalse(engine.isSessionActive)
    }

    @Test
    fun testStartStartsWorkingState() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()
        val state = engine.state.value
        assertTrue(state is TimerStatus.Working)
        state as TimerStatus.Working
        assertEquals(1200, state.remainingSeconds)
        assertEquals(0, state.elapsedSeconds)
        assertEquals(false, state.isScreenPaused)
        assertTrue(engine.isSessionActive)
    }

    @Test
    fun testTickingReachesBreak() {
        val shortPrefs = defaultPrefs.copy(workDurationMinutes = 1, restDurationSeconds = 20)
        val engine = VisionTimerEngine(shortPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()

        repeat(60) {
            fakeTime.advanceSeconds(1)
            engine.tickSecond()
        }

        val state = engine.state.value
        assertTrue("Expected RestBreak, got $state", state is TimerStatus.RestBreak)
        state as TimerStatus.RestBreak
        assertEquals(20, state.remainingSeconds)
        assertEquals(20, state.totalSeconds)
    }

    @Test
    fun testBreakCompletionAutoStartsNextWorkingSessionAndFiresCallback() {
        val shortPrefs = defaultPrefs.copy(workDurationMinutes = 20, restDurationSeconds = 20)
        val engine = VisionTimerEngine(shortPrefs, timeProvider = { fakeTime.currentMillis })
        var callbackFired = false
        engine.onBreakCompleted = { callbackFired = true }

        engine.start()
        engine.triggerBreak()

        engine.completeBreak()

        assertTrue("Break completed callback should have fired", callbackFired)
        val state = engine.state.value
        assertTrue("Expected next Working cycle, got $state", state is TimerStatus.Working)
        state as TimerStatus.Working
        assertEquals(1200, state.remainingSeconds)
        assertEquals(0, state.elapsedSeconds)
        assertFalse(state.isScreenPaused)
    }

    @Test
    fun testNaturalBreakResetAfterThreshold() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()

        // Work for 10 minutes (600 seconds)
        repeat(600) {
            fakeTime.advanceSeconds(1)
            engine.tickSecond()
        }

        // Screen turned off
        engine.onScreenOff()
        val pausedState = engine.state.value as TimerStatus.Working
        assertTrue(pausedState.isScreenPaused)

        // Screen stays off for 6 minutes (exceeds 5m natural break threshold)
        fakeTime.advanceMinutes(6)

        // Screen turned on -> resets accumulator and auto-starts fresh countdown!
        engine.onScreenOn()
        val resumedState = engine.state.value as TimerStatus.Working
        assertEquals(false, resumedState.isScreenPaused)
        assertEquals(0, resumedState.elapsedSeconds)
        assertEquals(1200, resumedState.remainingSeconds)
        assertTrue(engine.isSessionActive)
    }

    @Test
    fun testScreenOffUnderThresholdDoesNotResetAccumulator() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()

        // Work for 10 minutes (600 seconds)
        repeat(600) {
            fakeTime.advanceSeconds(1)
            engine.tickSecond()
        }

        // Screen off for only 2 minutes (under 5m threshold)
        engine.onScreenOff()
        fakeTime.advanceMinutes(2)
        engine.onScreenOn()

        val resumedState = engine.state.value as TimerStatus.Working
        assertEquals(false, resumedState.isScreenPaused)
        assertEquals(600, resumedState.elapsedSeconds)
        assertEquals(600, resumedState.remainingSeconds)
    }

    @Test
    fun testScreenOffDuringRestBreakAdvancesCountdown() {
        val shortPrefs = defaultPrefs.copy(workDurationMinutes = 1, restDurationSeconds = 20)
        val engine = VisionTimerEngine(shortPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()

        repeat(60) {
            fakeTime.advanceSeconds(1)
            engine.tickSecond()
        }

        assertTrue(engine.state.value is TimerStatus.RestBreak)

        // User locks screen to rest eyes
        engine.onScreenOff()
        // 20 seconds elapse while screen off
        fakeTime.advanceSeconds(20)
        engine.tickSecond()

        // Break finishes and next cycle begins automatically
        val nextState = engine.state.value
        assertTrue("Expected new Working cycle, got $nextState", nextState is TimerStatus.Working)
        assertTrue("Next cycle should remain paused while screen is off", (nextState as TimerStatus.Working).isScreenPaused)
    }

    @Test
    fun testManualStopCancelsSession() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()
        assertTrue(engine.isSessionActive)

        engine.stop()
        assertFalse(engine.isSessionActive)
        assertEquals(TimerStatus.Idle, engine.state.value)
    }

    @Test
    fun testDurationReductionTriggersImmediateBreak() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()

        // Elapsed 15 minutes
        repeat(900) {
            fakeTime.advanceSeconds(1)
            engine.tickSecond()
        }

        // User changes duration to 10 minutes in settings
        engine.updatePreferences(defaultPrefs.copy(workDurationMinutes = 10))

        assertTrue("Expected immediate RestBreak when elapsed exceeds new duration", engine.state.value is TimerStatus.RestBreak)
    }

    @Test
    fun testSnoozeTransitions() {
        val shortPrefs = defaultPrefs.copy(workDurationMinutes = 1, restDurationSeconds = 20)
        val engine = VisionTimerEngine(shortPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()

        repeat(60) {
            fakeTime.advanceSeconds(1)
            engine.tickSecond()
        }

        engine.snooze(durationSeconds = 300)
        val snoozeState = engine.state.value
        assertTrue(snoozeState is TimerStatus.Snoozed)
        assertEquals(300, (snoozeState as TimerStatus.Snoozed).remainingSeconds)

        repeat(300) {
            fakeTime.advanceSeconds(1)
            engine.tickSecond()
        }

        assertTrue("Expected RestBreak after snooze expires", engine.state.value is TimerStatus.RestBreak)
    }

    @Test
    fun restoredScreenOffPauseAppliesNaturalBreak() {
        val t0 = fakeTime.currentMillis
        val paused = TimerStatus.Working(
            remainingSeconds = 600,
            elapsedSeconds = 600,
            totalSeconds = 1200,
            pauseReason = PauseReason.SCREEN_OFF,
            remainingAtPauseMs = 600_000L
        )
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })

        engine.restore(SessionSnapshot(paused, true, bootCount = 1, screenOffAtMs = t0))
        assertEquals(t0, engine.screenOffAtMs)
        fakeTime.advanceMinutes(5)
        fakeTime.advanceSeconds(1)
        engine.onScreenOn()

        val state = engine.state.value as TimerStatus.Working
        assertEquals(PauseReason.NONE, state.pauseReason)
        assertEquals(1200, state.remainingSeconds)
        assertEquals(0, state.elapsedSeconds)
    }

    @Test
    fun snoozedWithNaturalBreakStartsFreshWorking() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()
        engine.snooze()
        engine.onScreenOff()
        fakeTime.advanceMinutes(5)
        engine.onScreenOn()

        val state = engine.state.value
        assertTrue("Expected fresh Working, got $state", state is TimerStatus.Working)
        state as TimerStatus.Working
        assertEquals(1200, state.remainingSeconds)
        assertEquals(PauseReason.NONE, state.pauseReason)
    }

    @Test
    fun restBreakEndingWhileScreenOffCompletesSilently() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        val audibleCalls = mutableListOf<Boolean>()
        engine.onBreakCompleted = { audibleCalls.add(it) }
        engine.start()
        engine.triggerBreak()
        engine.onScreenOff()
        fakeTime.advanceSeconds(30)
        engine.onScreenOn()

        assertTrue(engine.state.value is TimerStatus.Working)
        assertEquals(listOf(false), audibleCalls)
    }

    @Test
    fun userCompleteBreakIsAudible() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        val audibleCalls = mutableListOf<Boolean>()
        engine.onBreakCompleted = { audibleCalls.add(it) }
        engine.start()
        engine.triggerBreak()
        engine.completeBreak()

        assertEquals(listOf(true), audibleCalls)
    }

    @Test
    fun restBreakEndingWithScreenOnIsAudible() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        val audibleCalls = mutableListOf<Boolean>()
        engine.onBreakCompleted = { audibleCalls.add(it) }
        engine.start()
        engine.triggerBreak()
        fakeTime.advanceSeconds(20)
        engine.tickSecond()

        assertEquals(listOf(true), audibleCalls)
    }

    private fun longEnabledPrefs() = defaultPrefs.copy(
        longBreaksEnabled = true,
        longBreakIntervalCycles = 3,
        longBreakDurationMinutes = 5
    )

    @Test
    fun longBreaksAreOffByDefaultAndNeverTrigger() {
        val engine = VisionTimerEngine(defaultPrefs, timeProvider = { fakeTime.currentMillis })
        engine.start()
        repeat(4) {
            engine.triggerBreak()
            val state = engine.state.value as TimerStatus.RestBreak
            assertFalse(state.isLongBreak)
            assertEquals(20, state.totalSeconds)
            assertTrue(state.ideaId in BreakIdeaCatalog.shortIdeas.map { it.id })
            engine.completeBreak()
        }
    }

    @Test
    fun everyThirdCycleIsLongAndCompletionResetsCounter() {
        val engine = VisionTimerEngine(longEnabledPrefs(), timeProvider = { fakeTime.currentMillis })
        engine.start()
        repeat(2) {
            engine.triggerBreak()
            assertFalse((engine.state.value as TimerStatus.RestBreak).isLongBreak)
            engine.completeBreak()
        }
        assertEquals(2, engine.shortBreaksSinceLongBreak)
        engine.triggerBreak()
        val long = engine.state.value as TimerStatus.RestBreak
        assertTrue(long.isLongBreak)
        assertEquals(300, long.totalSeconds)
        assertTrue(long.ideaId in BreakIdeaCatalog.longIdeas.map { it.id })
        engine.completeBreak()
        assertEquals(0, engine.shortBreaksSinceLongBreak)
        engine.triggerBreak()
        assertFalse((engine.state.value as TimerStatus.RestBreak).isLongBreak)
    }

    @Test
    fun snoozedLongBreakKeepsPendingTypeAndDisableConvertsItToShort() {
        val engine = VisionTimerEngine(longEnabledPrefs(), timeProvider = { fakeTime.currentMillis })
        engine.start()
        repeat(2) {
            engine.triggerBreak()
            engine.completeBreak()
        }
        engine.triggerBreak()
        engine.snooze(durationSeconds = 60)
        val snoozed = engine.state.value as TimerStatus.Snoozed
        assertTrue(snoozed.isLongBreak)
        assertTrue(snoozed.sessionKey().contains("L"))
        engine.triggerBreak()
        assertTrue((engine.state.value as TimerStatus.RestBreak).isLongBreak)
        engine.snooze(durationSeconds = 60)
        engine.updatePreferences(longEnabledPrefs().copy(longBreaksEnabled = false))
        assertFalse((engine.state.value as TimerStatus.Snoozed).isLongBreak)
        assertEquals(0, engine.shortBreaksSinceLongBreak)
        engine.triggerBreak()
        assertFalse((engine.state.value as TimerStatus.RestBreak).isLongBreak)
    }

    @Test
    fun disablingLongBreaksDoesNotChangeActiveLongBreak() {
        val engine = VisionTimerEngine(longEnabledPrefs(), timeProvider = { fakeTime.currentMillis })
        engine.start()
        repeat(2) {
            engine.triggerBreak()
            engine.completeBreak()
        }
        engine.triggerBreak()
        engine.updatePreferences(longEnabledPrefs().copy(longBreaksEnabled = false))
        val state = engine.state.value as TimerStatus.RestBreak
        assertTrue(state.isLongBreak)
        assertEquals(300, state.totalSeconds)
        engine.completeBreak()
        assertEquals(0, engine.shortBreaksSinceLongBreak)
    }

    @Test
    fun onlyMatchingActiveDurationResizesAnchoredToBreakStart() {
        val prefs = longEnabledPrefs().copy(longBreakDurationMinutes = 2)
        val engine = VisionTimerEngine(prefs, timeProvider = { fakeTime.currentMillis })
        engine.start()
        repeat(2) {
            engine.triggerBreak()
            engine.completeBreak()
        }
        engine.triggerBreak()
        fakeTime.advanceSeconds(30)
        engine.updatePreferences(prefs.copy(restDurationSeconds = 60))
        var state = engine.state.value as TimerStatus.RestBreak
        assertEquals(120, state.totalSeconds)
        engine.updatePreferences(prefs.copy(longBreakDurationMinutes = 1))
        state = engine.state.value as TimerStatus.RestBreak
        assertEquals(60, state.totalSeconds)
        assertEquals(30, state.remainingSeconds)
    }

    @Test
    fun intervalChangeClampsCounterAndNaturalBreakResetsIt() {
        val engine = VisionTimerEngine(longEnabledPrefs(), timeProvider = { fakeTime.currentMillis })
        engine.start()
        repeat(2) {
            engine.triggerBreak()
            engine.completeBreak()
        }
        engine.updatePreferences(longEnabledPrefs().copy(longBreakIntervalCycles = 2))
        assertEquals(1, engine.shortBreaksSinceLongBreak)
        engine.onScreenOff()
        fakeTime.advanceMinutes(6)
        engine.onScreenOn()
        assertEquals(0, engine.shortBreaksSinceLongBreak)
        engine.triggerBreak()
        assertFalse((engine.state.value as TimerStatus.RestBreak).isLongBreak)
    }

    @Test
    fun ideasAreSelectedEvenWhenSuggestionsAreHidden() {
        val prefs = longEnabledPrefs().copy(breakSuggestionsEnabled = false)
        val engine = VisionTimerEngine(prefs, timeProvider = { fakeTime.currentMillis })
        engine.start()
        engine.triggerBreak()
        val state = engine.state.value as TimerStatus.RestBreak
        assertTrue(state.ideaId in BreakIdeaCatalog.shortIdeas.map { it.id })
        assertEquals(state.ideaId, engine.lastShortIdeaId)
    }

    @Test
    fun restoredLastShortIdeaIsNotRepeated() {
        val last = BreakIdeaCatalog.shortIdeas.first().id
        val engine = VisionTimerEngine(longEnabledPrefs(), timeProvider = { fakeTime.currentMillis })
        engine.restore(
            SessionSnapshot(
                status = TimerStatus.Working(remainingSeconds = 600, elapsedSeconds = 600, totalSeconds = 1200),
                isSessionActive = true,
                bootCount = 1,
                screenOffAtMs = 0L,
                shortBreaksSinceLongBreak = 0,
                lastShortIdeaId = last.wireId,
                lastLongIdeaId = null
            )
        )
        engine.triggerBreak()
        val state = engine.state.value as TimerStatus.RestBreak
        assertFalse(state.isLongBreak)
        assertNotEquals(last, state.ideaId)
        assertTrue(state.ideaId in BreakIdeaCatalog.shortIdeas.map { it.id })
    }
}
