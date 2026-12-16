package `in`.rahulja.vision202020.domain
import `in`.rahulja.vision202020.data.session.SessionSnapshotCodec
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Characterization of the snapshot v3 wire contract (plan §9): version gate,
 * per-kind total bounds, counter range, idea-ID syntax and structural rejects.
 * Raw payloads are built by hand so the wire format itself is pinned.
 */
class CharacterizationCodecTest {

    private fun raw(body: String, version: String = "3", count: String = "0") = "$version|1|5|0|$count|-|-|$body"

    @Test
    fun `legacy versions and blank payloads are rejected`() {
        assertNull(SessionSnapshotCodec.decode(null))
        assertNull(SessionSnapshotCodec.decode(""))
        assertNull(SessionSnapshotCodec.decode("   "))
        assertNull(SessionSnapshotCodec.decode(raw("I", version = "1")))
        assertNull(SessionSnapshotCodec.decode(raw("I", version = "2")))
        assertNotNull(SessionSnapshotCodec.decode(raw("I")))
    }

    @Test
    fun `short rest totals must stay within 15 to 60 seconds`() {
        assertNull(SessionSnapshotCodec.decode(raw("R:14:14:1000:S:-")))
        assertNotNull(SessionSnapshotCodec.decode(raw("R:15:15:1000:S:-")))
        assertNotNull(SessionSnapshotCodec.decode(raw("R:60:60:1000:S:-")))
        assertNull(SessionSnapshotCodec.decode(raw("R:61:61:1000:S:-")))
    }

    @Test
    fun `long rest totals must stay within 60 to 900 seconds`() {
        assertNull(SessionSnapshotCodec.decode(raw("R:59:59:1000:L:-")))
        assertNotNull(SessionSnapshotCodec.decode(raw("R:60:60:1000:L:-")))
        assertNotNull(SessionSnapshotCodec.decode(raw("R:900:900:1000:L:-")))
        assertNull(SessionSnapshotCodec.decode(raw("R:901:901:1000:L:-")))
        // Kind/total mismatch: a 30s total can never be a long break.
        assertNull(SessionSnapshotCodec.decode(raw("R:30:30:1000:L:-")))
    }

    @Test
    fun `remaining may never exceed the total`() {
        assertNull(SessionSnapshotCodec.decode(raw("R:31:30:1000:S:-")))
        assertNull(SessionSnapshotCodec.decode(raw("S:301:300:1000:S")))
        assertNull(SessionSnapshotCodec.decode(raw("W:1201:0:1200:NONE:0:0")))
    }

    @Test
    fun `snoozed totals must stay within the producer maximum`() {
        assertNull(SessionSnapshotCodec.decode(raw("S:0:0:1000:S")))
        assertNotNull(SessionSnapshotCodec.decode(raw("S:600:600:1000:L")))
        assertNull(SessionSnapshotCodec.decode(raw("S:601:601:1000:S")))
    }

    @Test
    fun `working totals and paused remainder stay within producer bounds`() {
        assertNotNull(SessionSnapshotCodec.decode(raw("W:1800:0:1800:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(raw("W:1801:0:1801:NONE:0:0")))
        assertNull(SessionSnapshotCodec.decode(raw("W:100:0:100:MANUAL:0:100001")))
        assertNotNull(SessionSnapshotCodec.decode(raw("W:100:0:100:MANUAL:0:100000")))
    }

    @Test
    fun `short-break counter must stay within zero to five`() {
        assertNotNull(SessionSnapshotCodec.decode(raw("I", count = "5")))
        assertNull(SessionSnapshotCodec.decode(raw("I", count = "6")))
        assertNull(SessionSnapshotCodec.decode(raw("I", count = "-1")))
    }

    @Test
    fun `idea ids must match the wire syntax in every position`() {
        assertNotNull(SessionSnapshotCodec.decode(raw("R:20:20:1000:S:blink_slow_full")))
        assertNull(SessionSnapshotCodec.decode(raw("R:20:20:1000:S:BAD-ID")))
        assertNull(SessionSnapshotCodec.decode(raw("R:20:20:1000:S:${"a".repeat(41)}")))
        assertNull(SessionSnapshotCodec.decode("3|1|5|0|0|BAD-ID|-|I"))
        assertNull(SessionSnapshotCodec.decode("3|1|5|0|0|-|BAD ID|I"))
    }

    @Test
    fun `structural corruption is rejected`() {
        assertNull(SessionSnapshotCodec.decode("3|1|5|0|0|-|-")) // missing body
        assertNull(SessionSnapshotCodec.decode("3|1|5|0|0|-|-|I|extra")) // extra part
        assertNull(SessionSnapshotCodec.decode(raw("R:20:20:1000:X:-"))) // unknown kind
        assertNull(SessionSnapshotCodec.decode(raw("W:100:0:100:BOGUS:0:0"))) // unknown pause reason
        assertNull(SessionSnapshotCodec.decode(raw("X:1"))) // unknown status tag
        assertNull(SessionSnapshotCodec.decode("3|1|-2|0|0|-|-|I")) // boot count below sentinel
        assertNull(SessionSnapshotCodec.decode("3|1|5|-1|0|-|-|I")) // negative screen-off
        assertNull(SessionSnapshotCodec.decode("3|2|5|0|0|-|-|I")) // active flag not 0/1
    }

    @Test
    fun `well-formed unknown idea ids decode to no idea instead of a raw string`() {
        val decoded = SessionSnapshotCodec.decode(raw("R:20:20:1000:S:removed_tip"))
        assertNotNull(decoded)
        assertEquals(null, (decoded!!.status as TimerStatus.RestBreak).ideaId)
    }

    @Test
    fun `round trip preserves every field of a long break snapshot`() {
        val snapshot = SessionSnapshot(
            status = TimerStatus.RestBreak(
                remainingSeconds = 240,
                totalSeconds = 300,
                breakStartedTimestampMs = 123_456L,
                kind = BreakKind.LONG,
                ideaId = BreakIdeaId.LONG_WALK_LOOP
            ),
            isSessionActive = true,
            bootCount = 7,
            screenOffAtMs = 999L,
            shortBreaksSinceLongBreak = 2,
            lastShortIdeaId = "blink_slow_full",
            lastLongIdeaId = "long_walk_loop"
        )
        assertEquals(snapshot, SessionSnapshotCodec.decode(SessionSnapshotCodec.encode(snapshot)))
        assertTrue(SessionSnapshotCodec.encode(snapshot).startsWith("3|1|7|999|2|"))
    }
}
