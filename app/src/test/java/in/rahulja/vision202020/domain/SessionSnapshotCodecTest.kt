package `in`.rahulja.vision202020.domain
import `in`.rahulja.vision202020.data.session.SessionSnapshotCodec
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.settings.PreferenceLimits
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.sessionKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSnapshotCodecTest {

    private fun payload(
        body: String,
        active: String = "1",
        bootCount: String = "7",
        screenOffAtMs: String = "0",
        shortCount: String = "0",
        lastShort: String = "-",
        lastLong: String = "-"
    ): String = "3|$active|$bootCount|$screenOffAtMs|$shortCount|$lastShort|$lastLong|$body"

    @Test
    fun `working snapshot round-trips`() {
        val snapshot = SessionSnapshot(
            status = TimerStatus.Working(
                remainingSeconds = 500,
                elapsedSeconds = 700,
                totalSeconds = 1200,
                pauseReason = PauseReason.MANUAL,
                remainingAtPauseMs = 500_000L
            ),
            isSessionActive = true,
            bootCount = 7,
            screenOffAtMs = 0L
        )

        val decoded = SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(snapshot))

        assertEquals(snapshot, decoded)
    }

    @Test
    fun `rest break and snoozed snapshots round-trip`() {
        val rest = SessionSnapshot(
            TimerStatus.RestBreak(
                remainingSeconds = 12,
                totalSeconds = 20,
                breakStartedTimestampMs = 999L,
                kind = BreakKind.SHORT,
                ideaId = BreakIdeaId.DISTANCE_FARTHEST
            ),
            true,
            7,
            0L,
            shortBreaksSinceLongBreak = 2,
            lastShortIdeaId = "blink_slow_full",
            lastLongIdeaId = "long_look_far"
        )
        val long = SessionSnapshot(
            TimerStatus.RestBreak(
                remainingSeconds = 250,
                totalSeconds = 300,
                breakStartedTimestampMs = 999L,
                kind = BreakKind.LONG,
                ideaId = BreakIdeaId.LONG_CLOSE_EYES
            ),
            true,
            7,
            0L
        )
        val snoozed = SessionSnapshot(
            TimerStatus.Snoozed(
                remainingSeconds = 200,
                totalSeconds = 300,
                deadlineTimestampMs = 1234L,
                kind = BreakKind.LONG
            ),
            true,
            7,
            0L
        )

        assertEquals(rest, SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(rest)))
        assertEquals(long, SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(long)))
        assertEquals(snoozed, SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(snoozed)))
    }

    @Test
    fun `idle snapshot round-trips`() {
        val idle = SessionSnapshot(TimerStatus.Idle, false, 7, 0L)
        assertEquals(idle, SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(idle)))
    }

    @Test
    fun `corrupt or foreign payloads decode to null`() {
        assertNull(SessionSnapshotCodec.decode(null))
        assertNull(SessionSnapshotCodec.decode(""))
        assertNull(SessionSnapshotCodec.decode("garbage"))
        assertNull(SessionSnapshotCodec.decode("3|1|X"))
        assertNull(SessionSnapshotCodec.decode("3|1|7|0|0|-|-|W:notanumber:0:1200:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode(payload("I", active = "x")))
        assertNull(SessionSnapshotCodec.decode(payload("I", bootCount = "x")))
        assertNull(SessionSnapshotCodec.decode(payload("I", screenOffAtMs = "x")))
        assertNull(SessionSnapshotCodec.decode(payload("I", shortCount = "x")))
        assertNull(SessionSnapshotCodec.decode(payload("I", lastShort = "BAD ID")))
        assertNull(SessionSnapshotCodec.decode(payload("I", lastLong = "UPPER")))
    }

    @Test
    fun v3RoundTrip() {
        val statuses = listOf(
            TimerStatus.Idle,
            TimerStatus.Working(
                remainingSeconds = 500,
                elapsedSeconds = 700,
                totalSeconds = 1200,
                pauseReason = PauseReason.SCREEN_OFF,
                deadlineTimestampMs = 42L,
                remainingAtPauseMs = 500_000L
            ),
            TimerStatus.RestBreak(remainingSeconds = 12, totalSeconds = 20, breakStartedTimestampMs = 999L),
            TimerStatus.RestBreak(
                remainingSeconds = 250,
                totalSeconds = 300,
                breakStartedTimestampMs = 999L,
                kind = BreakKind.LONG,
                ideaId = BreakIdeaId.LONG_LOOK_FAR
            ),
            TimerStatus.Snoozed(remainingSeconds = 200, totalSeconds = 300, deadlineTimestampMs = 1234L),
            TimerStatus.Snoozed(
                remainingSeconds = 200,
                totalSeconds = 300,
                deadlineTimestampMs = 1234L,
                kind = BreakKind.LONG
            )
        )
        for (status in statuses) {
            for (screenOffAtMs in listOf(0L, 123_456L)) {
                val snapshot = SessionSnapshot(status, true, bootCount = -1, screenOffAtMs = screenOffAtMs)
                val encoded = SessionSnapshotCodec.encode(snapshot)
                assertTrue(encoded.startsWith("3|1|-1|$screenOffAtMs|0|-|-|"))
                assertEquals(snapshot, SessionSnapshotCodec.decode(encoded))
            }
        }
    }

    @Test
    fun `extra or missing body fields decode to null`() {
        assertNull(SessionSnapshotCodec.decode(payload("I:extra")))
        assertNull(SessionSnapshotCodec.decode(payload("W:1:1:10:NONE:0:0:extra")))
        assertNull(SessionSnapshotCodec.decode(payload("W:1:1:10:NONE:0")))
        assertNull(SessionSnapshotCodec.decode(payload("R:1:10:0:S:-:extra")))
        assertNull(SessionSnapshotCodec.decode(payload("R:1:10:0:S")))
        assertNull(SessionSnapshotCodec.decode(payload("S:1:10:0:S:extra")))
        assertNull(SessionSnapshotCodec.decode(payload("S:1:10:0")))
    }

    @Test
    fun `negative numeric fields decode to null`() {
        assertNull(SessionSnapshotCodec.decode(payload("I", screenOffAtMs = "-1")))
        assertNull(SessionSnapshotCodec.decode(payload("I", shortCount = "-1")))
        assertNull(SessionSnapshotCodec.decode(payload("I", bootCount = "-2")))
        assertNull(SessionSnapshotCodec.decode(payload("W:-1:0:10:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(payload("W:1:-1:10:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(payload("W:1:0:-10:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(payload("W:1:0:10:NONE:-1:0")))
        assertNull(SessionSnapshotCodec.decode(payload("W:1:0:10:NONE:0:-1")))
        assertNull(SessionSnapshotCodec.decode(payload("R:1:-10:0:S:-")))
        assertNull(SessionSnapshotCodec.decode(payload("R:1:10:-1:S:-")))
        assertNull(SessionSnapshotCodec.decode(payload("S:1:-10:0:S")))
        assertNull(SessionSnapshotCodec.decode(payload("S:1:10:-1:S")))
    }

    @Test
    fun `zero total and impossible working counts decode to null`() {
        assertNull(SessionSnapshotCodec.decode(payload("W:0:0:0:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(payload("R:0:0:0:S:-")))
        assertNull(SessionSnapshotCodec.decode(payload("S:0:0:0:S")))
        assertNull(SessionSnapshotCodec.decode(payload("W:11:0:10:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(payload("W:0:11:10:NONE:0:0")))
    }

    @Test
    fun `remainingAtPauseMs above total decodes to null`() {
        // Critic-crafted: resume would anchor a ~11.6-day deadline against a 600s total.
        assertNull(SessionSnapshotCodec.decode(payload("W:540:60:600:MANUAL:900000:999999999")))
        assertNull(SessionSnapshotCodec.decode(payload("W:540:60:600:SCREEN_OFF:900000:600001")))
    }

    @Test
    fun `totals above producer maxima or mismatched type decode to null`() {
        // Producer maxima from PreferenceLimits (work 30min, short rest 60s, long rest 15min, snooze 10min).
        assertNull(SessionSnapshotCodec.decode(payload("W:10:0:2147483647:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(payload("W:10:0:1801:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(payload("R:10:61:0:S:-")))
        assertNull(SessionSnapshotCodec.decode(payload("R:10:901:0:L:-")))
        assertNull(SessionSnapshotCodec.decode(payload("R:10:59:0:L:-")))
        assertNull(SessionSnapshotCodec.decode(payload("R:10:10:0:L:-")))
        assertNull(SessionSnapshotCodec.decode(payload("R:10:20:0:X:-")))
        assertNull(SessionSnapshotCodec.decode(payload("S:10:601:0:S")))
        assertNull(SessionSnapshotCodec.decode(payload("S:10:20:0:X")))
    }

    @Test
    fun `rest and snoozed remaining above total decode to null`() {
        assertNull(SessionSnapshotCodec.decode(payload("R:999:20:1000:S:-")))
        assertNull(SessionSnapshotCodec.decode(payload("S:999:10:1060000:S")))
        assertNull(SessionSnapshotCodec.decode(payload("R:999:300:1000:L:long_look_far")))
    }

    @Test
    fun `counter and idea id bounds decode to null`() {
        assertNull(SessionSnapshotCodec.decode(payload("I", shortCount = "6")))
        assertNull(SessionSnapshotCodec.decode(payload("I", shortCount = "-1")))
        assertNull(SessionSnapshotCodec.decode(payload("I", lastShort = "")))
        assertNull(SessionSnapshotCodec.decode(payload("I", lastShort = "bad id")))
        assertNull(SessionSnapshotCodec.decode(payload("I", lastLong = "a".repeat(41))))
        assertNull(SessionSnapshotCodec.decode(payload("R:10:20:0:S:bad id")))
        assertNull(SessionSnapshotCodec.decode(payload("R:10:20:0:S:UPPER")))
    }

    @Test
    fun `producer-maximum snapshots round-trip`() {
        val working = SessionSnapshot(
            TimerStatus.Working(
                remainingSeconds = 1800,
                elapsedSeconds = 0,
                totalSeconds = 1800,
                pauseReason = PauseReason.SCREEN_OFF,
                deadlineTimestampMs = 1_800_000L,
                remainingAtPauseMs = 1_800_000L
            ),
            true,
            5,
            0L
        )
        val shortRest = SessionSnapshot(TimerStatus.RestBreak(60, 60, 1000L), true, 5, 0L)
        val longRest = SessionSnapshot(
            TimerStatus.RestBreak(900, 900, 1000L, kind = BreakKind.LONG, ideaId = BreakIdeaId.LONG_EMPTY_MINUTE),
            true,
            5,
            0L,
            shortBreaksSinceLongBreak = 5,
            lastShortIdeaId = "attention_rest_reading",
            lastLongIdeaId = "long_empty_minute"
        )
        val snoozed = SessionSnapshot(TimerStatus.Snoozed(600, 600, 601_000L, kind = BreakKind.LONG), true, 5, 0L)
        for (snapshot in listOf(working, shortRest, longRest, snoozed)) {
            assertEquals(snapshot, SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(snapshot)))
        }
    }

    @Test
    fun v1AndV2AreDiscarded() {
        assertNull(SessionSnapshotCodec.decode("1|1|W:500:700:1200:MANUAL:0:500000"))
        assertNull(SessionSnapshotCodec.decode("1|0|I"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|I"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|R:12:20:999"))
    }

    @Test
    fun `session key ignores per-second tick updates but distinguishes type and idea`() {
        val running = TimerStatus.Working(
            remainingSeconds = 100,
            elapsedSeconds = 20,
            totalSeconds = 120,
            deadlineTimestampMs = 5_000L
        )
        val ticked = running.copy(remainingSeconds = 99, elapsedSeconds = 21)
        assertEquals(running.sessionKey(), ticked.sessionKey())
        assertTrue(running.sessionKey() != TimerStatus.Idle.sessionKey())

        val shortBreak = TimerStatus.RestBreak(
            remainingSeconds = 18,
            totalSeconds = 20,
            breakStartedTimestampMs = 1000L,
            kind = BreakKind.SHORT,
            ideaId = BreakIdeaId.DISTANCE_FARTHEST
        )
        val shortTicked = shortBreak.copy(remainingSeconds = 17)
        val longBreak = shortBreak.copy(kind = BreakKind.LONG, ideaId = BreakIdeaId.LONG_LOOK_FAR)
        val otherIdea = shortBreak.copy(ideaId = BreakIdeaId.BLINK_SLOW_FULL)
        assertEquals(shortBreak.sessionKey(), shortTicked.sessionKey())
        assertNotEquals(shortBreak.sessionKey(), longBreak.sessionKey())
        assertNotEquals(shortBreak.sessionKey(), otherIdea.sessionKey())

        val snoozedShort = TimerStatus.Snoozed(200, 300, 1234L, kind = BreakKind.SHORT)
        val snoozedLong = snoozedShort.copy(kind = BreakKind.LONG)
        assertEquals(snoozedShort.sessionKey(), snoozedShort.copy(remainingSeconds = 199).sessionKey())
        assertNotEquals(snoozedShort.sessionKey(), snoozedLong.sessionKey())
    }
}
