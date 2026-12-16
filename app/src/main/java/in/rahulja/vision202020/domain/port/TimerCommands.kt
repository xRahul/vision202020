package `in`.rahulja.vision202020.domain.port

/**
 * Narrow command port to the timer service. UI and glanceable surfaces depend on
 * this port, never on service internals; the platform implementation builds the
 * foreground-service intents. Returns false when Android denies the start.
 */
interface TimerCommands {
    fun start(): Boolean
    fun pause(): Boolean
    fun resume(): Boolean
    fun reset(): Boolean
    fun stop(): Boolean
    fun triggerBreak(): Boolean
    fun completeBreak(fromBreakUi: Boolean = false): Boolean
    fun snooze(): Boolean

    /** QS tile / widget toggle, resolved by the service after restore. */
    fun toggle(): Boolean
}
