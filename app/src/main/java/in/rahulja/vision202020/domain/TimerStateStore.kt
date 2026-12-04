package `in`.rahulja.vision202020.domain

import kotlinx.coroutines.flow.StateFlow

/**
 * Interface for the single source of truth for timer state.
 * Only the implementing class can mutate state via [updateStatus].
 * All observers (UI, tile, widget, overlay) subscribe to [state].
 */
interface TimerStateStore {
    /** Read-only state stream for all observers. */
    val state: StateFlow<TimerStatus>

    /** Single-writer mutation — only the owner (VisionTimerService) should call this. */
    fun updateStatus(status: TimerStatus)
}
