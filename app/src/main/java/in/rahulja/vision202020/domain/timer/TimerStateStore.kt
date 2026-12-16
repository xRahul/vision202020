package `in`.rahulja.vision202020.domain.timer

import kotlinx.coroutines.flow.StateFlow

/**
 * Read-only interface for observing timer state.
 * All observers (UI, tile, widget, overlay) subscribe to this.
 */
interface TimerStateStore {
    /** Read-only state stream for all observers. */
    val state: StateFlow<TimerStatus>
}

/**
 * Write-only interface for mutating timer state.
 * Only VisionTimerService should hold a reference to this.
 */
interface TimerStateMutator {
    /** Single-writer mutation point. Call from any thread — StateFlow handles synchronization. */
    fun updateStatus(status: TimerStatus)
}
