package `in`.rahulja.vision202020.ui.breakui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.port.TimerCommands
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.strictSafeOnError
import `in`.rahulja.vision202020.domain.timer.TimerStateStore
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * State holder for the break screen: the shared timer status plus fail-closed
 * preferences. [preferences] stays null until the first successful (or strict-safe
 * fallback) emission, so an unloaded strict flag can never authorize a skip.
 * Also owns the cold-start guard and skip/snooze dispatch so the Activity only hosts Compose.
 */
class BreakViewModel(
    repository: PreferencesRepository,
    private val timerStateStore: TimerStateStore,
    private val timerCommands: TimerCommands
) : ViewModel() {

    val status: StateFlow<TimerStatus> = timerStateStore.state

    val preferences: StateFlow<UserPreferences?> = repository.preferencesFlow
        .strictSafeOnError(onError = { exception ->
            Log.w(TAG, "Preferences read failed; keeping strict defaults", exception)
        })
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    private val _shouldFinish = MutableStateFlow(false)
    val shouldFinish: StateFlow<Boolean> = _shouldFinish.asStateFlow()

    init {
        viewModelScope.launch {
            // Only finish after a break was actually observed: a cold process starts at
            // Idle and must not close the screen before the service restores its state.
            val sawBreak = withTimeoutOrNull(COLD_START_TIMEOUT_MS) {
                status.filter { it is TimerStatus.RestBreak }.first()
            } != null
            if (sawBreak) {
                status.filter { it !is TimerStatus.RestBreak }.first()
            }
            _shouldFinish.value = true
        }
    }

    fun onSkip() {
        if (!BreakActionPolicy.canSkipFromBreakScreen(preferences.value != null)) return
        if (status.value is TimerStatus.RestBreak) {
            timerCommands.completeBreak(fromBreakUi = true)
        }
        _shouldFinish.value = true
    }

    fun onSnooze() {
        if (status.value is TimerStatus.RestBreak) {
            timerCommands.snooze()
        }
        _shouldFinish.value = true
    }

    private companion object {
        const val TAG = "BreakViewModel"
        const val COLD_START_TIMEOUT_MS = 2_000L
    }
}
