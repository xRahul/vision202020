package `in`.rahulja.vision202020.service

import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns the one-second ticker. The engine keeps absolute deadlines, so the ticker
 * only translates time into display values; it never runs while the screen is off.
 */
class TickerController(private val scope: CoroutineScope, private val engine: VisionTimerEngine) {

    private var tickerJob: Job? = null

    val isActive: Boolean get() = tickerJob?.isActive == true

    fun start() {
        stop()
        tickerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                engine.tickSecond()
            }
        }
    }

    fun stop() {
        tickerJob?.cancel()
        tickerJob = null
    }

    /** Start the ticker only when a live countdown needs it. Never tick while the screen is off. */
    fun startIfRunning() {
        if (engine.screenOffAtMs != 0L) {
            stop()
            return
        }
        when (val status = engine.state.value) {
            is TimerStatus.Working -> if (!status.isScreenPaused) start() else stop()
            is TimerStatus.RestBreak, is TimerStatus.Snoozed -> start()
            is TimerStatus.Idle -> stop()
        }
    }
}
