package `in`.rahulja.vision202020.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSnapshotCodecTest {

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
            TimerStatus.RestBreak(remainingSeconds = 12, totalSeconds = 20, breakStartedTimestampMs = 999L),
            true,
            7,
            0L
        )
        val snoozed = SessionSnapshot(
            TimerStatus.Snoozed(remainingSeconds = 200, totalSeconds = 300, deadlineTimestampMs = 1234L),
            true,
            7,
            0L
        )

        assertEquals(rest, SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(rest)))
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
        assertNull(SessionSnapshotCodec.decode("1|1|X"))
        assertNull(SessionSnapshotCodec.decode("1|1|W:notanumber:0:1200:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|I"))
        assertNull(SessionSnapshotCodec.decode("2|1|x|0|I"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|x|I"))
    }

    @Test
    fun v2RoundTrip() {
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
            TimerStatus.Snoozed(remainingSeconds = 200, totalSeconds = 300, deadlineTimestampMs = 1234L)
        )
        for (status in statuses) {
            for (screenOffAtMs in listOf(0L, 123_456L)) {
                val snapshot = SessionSnapshot(status, true, bootCount = -1, screenOffAtMs = screenOffAtMs)
                val encoded = SessionSnapshotCodec.encode(snapshot)
                assertTrue(encoded.startsWith("2|1|-1|$screenOffAtMs|"))
                assertEquals(snapshot, SessionSnapshotCodec.decode(encoded))
            }
        }
    }

    @Test
    fun `extra or missing body fields decode to null`() {
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|I:extra"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:1:1:10:NONE:0:0:extra"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:1:1:10:NONE:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|R:1:10:0:extra"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|R:1:10"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|S:1:10:0:extra"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|S:1:10"))
    }

    @Test
    fun `negative numeric fields decode to null`() {
        assertNull(SessionSnapshotCodec.decode("2|1|7|-1|I"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:-1:0:10:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:1:-1:10:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:1:0:-10:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:1:0:10:NONE:-1:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:1:0:10:NONE:0:-1"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|R:1:-10:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|R:1:10:-1"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|S:1:-10:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|S:1:10:-1"))
        assertNull(SessionSnapshotCodec.decode("2|1|-2|0|I"))
    }

    @Test
    fun `zero total and impossible working counts decode to null`() {
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:0:0:0:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|R:0:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|S:0:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:11:0:10:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|7|0|W:0:11:10:NONE:0:0"))
    }

    @Test
    fun `remainingAtPauseMs above total decodes to null`() {
        // Critic-crafted: resume would anchor a ~11.6-day deadline against a 600s total.
        assertNull(SessionSnapshotCodec.decode("2|1|5|0|W:540:60:600:MANUAL:900000:999999999"))
        assertNull(SessionSnapshotCodec.decode("2|1|5|0|W:540:60:600:SCREEN_OFF:900000:600001"))
    }

    @Test
    fun `totals above producer maxima decode to null`() {
        // Producer maxima from PreferenceLimits (work 30min, rest 60s, snooze 10min).
        assertNull(SessionSnapshotCodec.decode("2|1|5|0|W:10:0:2147483647:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|5|0|W:10:0:1801:NONE:0:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|5|0|R:10:61:0"))
        assertNull(SessionSnapshotCodec.decode("2|1|5|0|S:10:601:0"))
    }

    @Test
    fun `rest and snoozed remaining above total decode to null`() {
        assertNull(SessionSnapshotCodec.decode("2|1|5|0|R:999:20:1000"))
        assertNull(SessionSnapshotCodec.decode("2|1|5|0|S:999:10:1060000"))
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
        val rest = SessionSnapshot(TimerStatus.RestBreak(60, 60, 1000L), true, 5, 0L)
        val snoozed = SessionSnapshot(TimerStatus.Snoozed(600, 600, 601_000L), true, 5, 0L)
        for (snapshot in listOf(working, rest, snoozed)) {
            assertEquals(snapshot, SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(snapshot)))
        }
    }

    @Test
    fun v1IsDiscarded() {
        assertNull(SessionSnapshotCodec.decode("1|1|W:500:700:1200:MANUAL:0:500000"))
        assertNull(SessionSnapshotCodec.decode("1|0|I"))
    }

    @Test
    fun `session key ignores per-second tick updates`() {
        val running = TimerStatus.Working(
            remainingSeconds = 100,
            elapsedSeconds = 20,
            totalSeconds = 120,
            deadlineTimestampMs = 5_000L
        )
        val ticked = running.copy(remainingSeconds = 99, elapsedSeconds = 21)

        assertEquals(running.sessionKey(), ticked.sessionKey())
        assertTrue(running.sessionKey() != TimerStatus.Idle.sessionKey())
    }
}
