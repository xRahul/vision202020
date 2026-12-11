package `in`.rahulja.vision202020.domain

/**
 * Survives process death. Absolute timestamps make restore accurate: the engine
 * recomputes remaining time from the deadline instead of trusting a tick count.
 */
data class SessionSnapshot(
    val status: TimerStatus,
    val isSessionActive: Boolean,
    /** `Settings.Global.BOOT_COUNT` at save time, -1 if unavailable. */
    val bootCount: Int,
    /** elapsedRealtime at screen-off; 0 means the screen is on. */
    val screenOffAtMs: Long
) {
    /** A restored session is only meaningful if it was active and not already Idle. */
    val isResumable: Boolean get() = isSessionActive && status !is TimerStatus.Idle
}

object SessionSnapshotCodec {

    const val VERSION = "2"

    // Producer maxima from PreferenceLimits coercion (work 30min, rest 60s, snooze 10min):
    // no legit engine state can exceed these totals.
    private const val WORKING_MAX_TOTAL_SECONDS = 1800
    private const val REST_MAX_TOTAL_SECONDS = 60
    private const val SNOOZED_MAX_TOTAL_SECONDS = 600

    fun encode(snapshot: SessionSnapshot): String {
        val active = if (snapshot.isSessionActive) "1" else "0"
        val body = when (val status = snapshot.status) {
            is TimerStatus.Idle -> "I"

            is TimerStatus.Working -> listOf(
                "W",
                status.remainingSeconds,
                status.elapsedSeconds,
                status.totalSeconds,
                status.pauseReason.name,
                status.deadlineTimestampMs,
                status.remainingAtPauseMs
            ).joinToString(":")

            is TimerStatus.RestBreak -> listOf(
                "R",
                status.remainingSeconds,
                status.totalSeconds,
                status.breakStartedTimestampMs
            ).joinToString(":")

            is TimerStatus.Snoozed -> listOf(
                "S",
                status.remainingSeconds,
                status.totalSeconds,
                status.deadlineTimestampMs
            ).joinToString(":")
        }
        return "$VERSION|$active|${snapshot.bootCount}|${snapshot.screenOffAtMs}|$body"
    }

    fun decode(raw: String?): SessionSnapshot? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split("|")
        if (parts.size != 5 || parts[0] != VERSION) return null
        val isActive = when (parts[1]) {
            "1" -> true
            "0" -> false
            else -> return null
        }
        val bootCount = parts[2].toIntOrNull() ?: return null
        // -1 is the unavailable-boot-count sentinel; anything below it is corrupt.
        if (bootCount < -1) return null
        val screenOffAtMs = parts[3].toLongOrNull() ?: return null
        if (screenOffAtMs < 0L) return null
        val fields = parts[4].split(":")
        val status = try {
            when (fields[0]) {
                "I" -> if (fields.size == 1) TimerStatus.Idle else return null

                "W" -> {
                    if (fields.size != 7) return null
                    val remaining = fields[1].toInt()
                    val elapsed = fields[2].toInt()
                    val total = fields[3].toInt()
                    val deadline = fields[5].toLong()
                    val remainingAtPause = fields[6].toLong()
                    // Engine invariants: counts never exceed the total, totals are positive and
                    // within the producer maximum, and a paused remainder can be at most the total.
                    if (remaining < 0 || elapsed < 0 || total !in 1..WORKING_MAX_TOTAL_SECONDS || deadline < 0L ||
                        remainingAtPause < 0L
                    ) {
                        return null
                    }
                    if (remaining > total || elapsed > total) return null
                    if (remainingAtPause > total * 1000L) return null
                    TimerStatus.Working(
                        remainingSeconds = remaining,
                        elapsedSeconds = elapsed,
                        totalSeconds = total,
                        pauseReason = PauseReason.valueOf(fields[4]),
                        deadlineTimestampMs = deadline,
                        remainingAtPauseMs = remainingAtPause
                    )
                }

                "R" -> {
                    if (fields.size != 4) return null
                    val remaining = fields[1].toInt()
                    val total = fields[2].toInt()
                    val started = fields[3].toLong()
                    if (remaining < 0 || total !in 1..REST_MAX_TOTAL_SECONDS || started < 0L) return null
                    if (remaining > total) return null
                    TimerStatus.RestBreak(
                        remainingSeconds = remaining,
                        totalSeconds = total,
                        breakStartedTimestampMs = started
                    )
                }

                "S" -> {
                    if (fields.size != 4) return null
                    val remaining = fields[1].toInt()
                    val total = fields[2].toInt()
                    val deadline = fields[3].toLong()
                    if (remaining < 0 || total !in 1..SNOOZED_MAX_TOTAL_SECONDS || deadline < 0L) return null
                    if (remaining > total) return null
                    TimerStatus.Snoozed(
                        remainingSeconds = remaining,
                        totalSeconds = total,
                        deadlineTimestampMs = deadline
                    )
                }

                else -> return null
            }
        } catch (e: RuntimeException) {
            // Corrupt or truncated snapshot: start clean rather than crash on boot.
            return null
        }
        return SessionSnapshot(status, isActive, bootCount, screenOffAtMs)
    }
}
