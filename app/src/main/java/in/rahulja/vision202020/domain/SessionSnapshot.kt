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
    val screenOffAtMs: Long,
    val shortBreaksSinceLongBreak: Int = 0,
    val lastShortIdeaId: String? = null,
    val lastLongIdeaId: String? = null
) {
    /** A restored session is only meaningful if it was active and not already Idle. */
    val isResumable: Boolean get() = isSessionActive && status !is TimerStatus.Idle
}

object SessionSnapshotCodec {

    const val VERSION = "3"

    // Producer maxima from PreferenceLimits coercion (work 30min, short rest 60s,
    // long rest 15min, snooze 10min): no legit engine state can exceed these totals.
    private const val WORKING_MAX_TOTAL_SECONDS = 1800
    private const val SHORT_REST_MIN_TOTAL_SECONDS = 15
    private const val SHORT_REST_MAX_TOTAL_SECONDS = 60
    private const val LONG_REST_MIN_TOTAL_SECONDS = 60
    private const val LONG_REST_MAX_TOTAL_SECONDS = 900
    private const val SNOOZED_MAX_TOTAL_SECONDS = 600
    private const val MAX_SHORT_BREAKS_SINCE_LONG = 5
    private const val NULL_ID = "-"
    private val IDEA_ID_REGEX = Regex("[a-z0-9_]{1,40}")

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
                status.breakStartedTimestampMs,
                if (status.isLongBreak) "L" else "S",
                status.ideaId ?: NULL_ID
            ).joinToString(":")

            is TimerStatus.Snoozed -> listOf(
                "S",
                status.remainingSeconds,
                status.totalSeconds,
                status.deadlineTimestampMs,
                if (status.isLongBreak) "L" else "S"
            ).joinToString(":")
        }
        return listOf(
            VERSION,
            active,
            snapshot.bootCount,
            snapshot.screenOffAtMs,
            snapshot.shortBreaksSinceLongBreak,
            snapshot.lastShortIdeaId ?: NULL_ID,
            snapshot.lastLongIdeaId ?: NULL_ID,
            body
        ).joinToString("|")
    }

    fun decode(raw: String?): SessionSnapshot? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split("|")
        if (parts.size != 8 || parts[0] != VERSION) return null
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
        val shortBreaksSinceLongBreak = parts[4].toIntOrNull() ?: return null
        if (shortBreaksSinceLongBreak !in 0..MAX_SHORT_BREAKS_SINCE_LONG) return null
        val lastShortIdeaId = if (parts[5] == NULL_ID) null else parts[5].takeIf { IDEA_ID_REGEX.matches(it) } ?: return null
        val lastLongIdeaId = if (parts[6] == NULL_ID) null else parts[6].takeIf { IDEA_ID_REGEX.matches(it) } ?: return null
        val fields = parts[7].split(":")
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
                    if (fields.size != 6) return null
                    val remaining = fields[1].toInt()
                    val total = fields[2].toInt()
                    val started = fields[3].toLong()
                    val isLongBreak = when (fields[4]) {
                        "S" -> false
                        "L" -> true
                        else -> return null
                    }
                    val ideaId = if (fields[5] == NULL_ID) null else fields[5].takeIf { IDEA_ID_REGEX.matches(it) } ?: return null
                    val totalRange = if (isLongBreak) {
                        LONG_REST_MIN_TOTAL_SECONDS..LONG_REST_MAX_TOTAL_SECONDS
                    } else {
                        SHORT_REST_MIN_TOTAL_SECONDS..SHORT_REST_MAX_TOTAL_SECONDS
                    }
                    if (remaining < 0 || total !in totalRange || started < 0L) return null
                    if (remaining > total) return null
                    TimerStatus.RestBreak(
                        remainingSeconds = remaining,
                        totalSeconds = total,
                        breakStartedTimestampMs = started,
                        isLongBreak = isLongBreak,
                        ideaId = ideaId
                    )
                }

                "S" -> {
                    if (fields.size != 5) return null
                    val remaining = fields[1].toInt()
                    val total = fields[2].toInt()
                    val deadline = fields[3].toLong()
                    val isLongBreak = when (fields[4]) {
                        "S" -> false
                        "L" -> true
                        else -> return null
                    }
                    if (remaining < 0 || total !in 1..SNOOZED_MAX_TOTAL_SECONDS || deadline < 0L) return null
                    if (remaining > total) return null
                    TimerStatus.Snoozed(
                        remainingSeconds = remaining,
                        totalSeconds = total,
                        deadlineTimestampMs = deadline,
                        isLongBreak = isLongBreak
                    )
                }

                else -> return null
            }
        } catch (e: RuntimeException) {
            // Corrupt or truncated snapshot: start clean rather than crash on boot.
            return null
        }
        return SessionSnapshot(
            status = status,
            isSessionActive = isActive,
            bootCount = bootCount,
            screenOffAtMs = screenOffAtMs,
            shortBreaksSinceLongBreak = shortBreaksSinceLongBreak,
            lastShortIdeaId = lastShortIdeaId,
            lastLongIdeaId = lastLongIdeaId
        )
    }
}
