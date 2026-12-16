package `in`.rahulja.vision202020.data
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import `in`.rahulja.vision202020.data.session.DataStoreSessionStore
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SessionStoreTest {

    @get:Rule
    val tmpFolder: TemporaryFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher + Job())

    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: DataStoreSessionStore

    @Before
    fun setup() {
        dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tmpFolder.newFile("session.preferences_pb") }
        )
        store = DataStoreSessionStore(dataStore)
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    @Test
    fun `load returns null before anything is saved`() = runTest(testDispatcher) {
        assertNull(store.load(BOOT, nowElapsedMs = 0L))
    }

    @Test
    fun `saved running session round-trips`() = runTest(testDispatcher) {
        val snapshot = SessionSnapshot(
            TimerStatus.Working(
                remainingSeconds = 900,
                elapsedSeconds = 300,
                totalSeconds = 1200,
                pauseReason = PauseReason.NONE,
                deadlineTimestampMs = 999_000L
            ),
            isSessionActive = true,
            bootCount = BOOT,
            screenOffAtMs = 0L
        )

        store.save(snapshot)

        assertEquals(snapshot, store.load(BOOT, nowElapsedMs = 0L))
        assertTrue(store.load(BOOT, nowElapsedMs = 0L)!!.isResumable)
    }

    @Test
    fun `clear removes the saved session`() = runTest(testDispatcher) {
        store.save(SessionSnapshot(TimerStatus.Idle, isSessionActive = false, bootCount = BOOT, screenOffAtMs = 0L))
        store.clear()

        assertNull(store.load(BOOT, nowElapsedMs = 0L))
    }

    @Test
    fun clearLegacyRemovesOldKey() = runTest(testDispatcher) {
        val legacyKey = stringPreferencesKey("active_session_snapshot")
        val otherKey = stringPreferencesKey("other")
        val prefsStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tmpFolder.newFile("legacy.preferences_pb") }
        )
        prefsStore.edit {
            it[legacyKey] = "stale"
            it[otherKey] = "keep"
        }

        store.clearLegacy(prefsStore)

        val result = prefsStore.data.first()
        assertNull(result[legacyKey])
        assertEquals("keep", result[otherKey])
    }

    @Test
    fun `idle or inactive snapshots are not resumable`() {
        assertFalse(SessionSnapshot(TimerStatus.Idle, true, BOOT, 0L).isResumable)
        assertFalse(
            SessionSnapshot(
                TimerStatus.Working(remainingSeconds = 10, elapsedSeconds = 0, totalSeconds = 10),
                isSessionActive = false,
                bootCount = BOOT,
                screenOffAtMs = 0L
            ).isResumable
        )
    }

    @Test
    fun otherBootIsRejected() = runTest(testDispatcher) {
        store.save(workingSnapshot(deadline = 10_000L, bootCount = BOOT))

        assertNull(store.load(BOOT + 1, nowElapsedMs = 5_000L))
    }

    @Test
    fun unknownBootCountWithFarFutureDeadlineIsRejected() = runTest(testDispatcher) {
        val now = 1_000_000L
        val snapshot = workingSnapshot(deadline = now + 2 * HOUR_MS, bootCount = -1)
        store.save(snapshot)

        assertNull(store.load(-1, nowElapsedMs = now))
    }

    @Test
    fun futureWorkingDeadlineIsRejected() = runTest(testDispatcher) {
        val now = 1_000_000L
        store.save(workingSnapshot(deadline = now + 10 * 60_000L, bootCount = BOOT))

        assertNull(store.load(BOOT, nowElapsedMs = now))
    }

    @Test
    fun futureSnoozedDeadlineIsRejected() = runTest(testDispatcher) {
        val now = 1_000_000L
        store.save(
            SessionSnapshot(
                TimerStatus.Snoozed(remainingSeconds = 10, totalSeconds = 10, deadlineTimestampMs = now + 10 * 60_000L),
                isSessionActive = true,
                bootCount = BOOT,
                screenOffAtMs = 0L
            )
        )

        assertNull(store.load(BOOT, nowElapsedMs = now))
    }

    @Test
    fun futureRestBreakStartIsRejected() = runTest(testDispatcher) {
        val now = 1_000_000L
        store.save(
            SessionSnapshot(
                TimerStatus.RestBreak(remainingSeconds = 10, totalSeconds = 20, breakStartedTimestampMs = now + 120_000L),
                isSessionActive = true,
                bootCount = BOOT,
                screenOffAtMs = 0L
            )
        )

        assertNull(store.load(BOOT, nowElapsedMs = now))
    }

    @Test
    fun unknownBootCountIsNeverTrustedEvenWhenPlausible() = runTest(testDispatcher) {
        val now = 1_000_000L
        store.save(workingSnapshot(deadline = now + 10_000L, bootCount = -1))

        assertNull(store.load(-1, nowElapsedMs = now))
    }

    @Test
    fun bothUnknownManualPausedSnapshotIsRejected() = runTest(testDispatcher) {
        // Critic-crafted paused snapshot: always "plausible" under anchor checks, so only the
        // -1 rule can reject it.
        store.save(
            SessionSnapshot(
                TimerStatus.Working(
                    remainingSeconds = 600,
                    elapsedSeconds = 600,
                    totalSeconds = 1200,
                    pauseReason = PauseReason.MANUAL,
                    deadlineTimestampMs = 1_200_000L,
                    remainingAtPauseMs = 600_000L
                ),
                isSessionActive = true,
                bootCount = -1,
                screenOffAtMs = 0L
            )
        )

        assertNull(store.load(-1, nowElapsedMs = 300_000L))
    }

    @Test
    fun sameRealBootWithDeadlineAtExactBoundIsKept() = runTest(testDispatcher) {
        val now = 1_000_000L
        val snapshot = workingSnapshot(deadline = now + 10_000L, bootCount = BOOT)
        store.save(snapshot)

        assertEquals(snapshot, store.load(BOOT, nowElapsedMs = now))

        store.save(workingSnapshot(deadline = now + 10_001L, bootCount = BOOT))
        assertNull(store.load(BOOT, nowElapsedMs = now))
    }

    @Test
    fun pausedSnapshotWithStaleDeadlineAfterDurationShrinkIsKept() = runTest(testDispatcher) {
        // Start 1800s, pause, shrink to 600s: the paused deadline field is stale/ignored
        // downstream, so the NONE deadline bound must not reject this.
        val snapshot = SessionSnapshot(
            TimerStatus.Working(
                remainingSeconds = 540,
                elapsedSeconds = 60,
                totalSeconds = 600,
                pauseReason = PauseReason.MANUAL,
                deadlineTimestampMs = 1_800_000L,
                remainingAtPauseMs = 540_000L
            ),
            isSessionActive = true,
            bootCount = BOOT,
            screenOffAtMs = 0L
        )
        store.save(snapshot)

        assertEquals(snapshot, store.load(BOOT, nowElapsedMs = 100_000L))
    }

    @Test
    fun unknownCurrentBootWithRealSnapshotBootIsRejected() = runTest(testDispatcher) {
        val now = 1_000_000L
        // Snapshot has real boot count (5), but current device returns -1;
        // deadline is not far-future, so mismatch alone must reject.
        store.save(workingSnapshot(deadline = now + 10_000L, bootCount = BOOT))

        assertNull(store.load(-1, nowElapsedMs = now))
    }

    @Test
    fun futureScreenOffIsRejected() = runTest(testDispatcher) {
        val now = 1_000_000L
        store.save(workingSnapshot(deadline = now + 10_000L, bootCount = BOOT).copy(screenOffAtMs = now + 5_000L))

        assertNull(store.load(BOOT, nowElapsedMs = now))
    }

    @Test
    fun pastScreenOffIsKept() = runTest(testDispatcher) {
        val now = 1_000_000L
        val snapshot = workingSnapshot(deadline = now + 10_000L, bootCount = BOOT).copy(screenOffAtMs = now - 5_000L)
        store.save(snapshot)

        assertEquals(snapshot, store.load(BOOT, nowElapsedMs = now))
    }

    private fun workingSnapshot(deadline: Long, bootCount: Int) = SessionSnapshot(
        TimerStatus.Working(
            remainingSeconds = 10,
            elapsedSeconds = 0,
            totalSeconds = 10,
            deadlineTimestampMs = deadline
        ),
        isSessionActive = true,
        bootCount = bootCount,
        screenOffAtMs = 0L
    )

    private companion object {
        const val BOOT = 5
        const val HOUR_MS = 3_600_000L
    }
}
