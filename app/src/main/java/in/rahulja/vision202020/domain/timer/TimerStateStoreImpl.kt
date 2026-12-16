package `in`.rahulja.vision202020.domain.timer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Default implementation of [TimerStateStore] and [TimerStateMutator].
 * Enforces single-writer pattern: only [updateStatus] can mutate state.
 * Safe for multi-threaded access via StateFlow's thread-safe updates.
 */
class TimerStateStoreImpl :
    TimerStateStore,
    TimerStateMutator {

    private val _state = MutableStateFlow<TimerStatus>(TimerStatus.Idle)
    override val state: StateFlow<TimerStatus> = _state

    /**
     * Single-writer mutation point.
     * Call from any thread — StateFlow handles synchronization.
     * Only VisionTimerService should hold a reference to call this.
     */
    override fun updateStatus(status: TimerStatus) {
        _state.value = status
    }
}
