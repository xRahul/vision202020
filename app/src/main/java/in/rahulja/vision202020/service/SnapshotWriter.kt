package `in`.rahulja.vision202020.service

import `in`.rahulja.vision202020.domain.port.SessionRepository
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import `in`.rahulja.vision202020.domain.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Builds session snapshots synchronously from the engine and writes them on the
 * single sequential write dispatcher, so an older write can never overtake a newer one.
 */
class SnapshotWriter(
    private val engine: VisionTimerEngine,
    private val sessionStore: SessionRepository,
    private val applicationScope: CoroutineScope,
    private val bootCountProvider: () -> Int,
    private val writeDispatcher: CoroutineDispatcher
) {

    fun save(status: TimerStatus) {
        val snapshot = SessionSnapshot(
            status = status,
            isSessionActive = engine.isSessionActive,
            bootCount = bootCountProvider(),
            screenOffAtMs = engine.screenOffAtMs,
            shortBreaksSinceLongBreak = engine.shortBreaksSinceLongBreak,
            lastShortIdeaId = engine.lastShortIdeaId?.wireId,
            lastLongIdeaId = engine.lastLongIdeaId?.wireId
        )
        applicationScope.launch(writeDispatcher) {
            runCatchingCancellable { sessionStore.save(snapshot) }
        }
    }

    /** Fire-and-forget clear on the write lane (deferred-command path in the controller). */
    fun clearAsync() {
        applicationScope.launch(writeDispatcher) {
            runCatchingCancellable { sessionStore.clear() }
        }
    }

    /**
     * Awaited clear for the stop lane: bounded by [timeoutMs] so stopSelf is never starved.
     * Returns true only when the store clear completed successfully before the timeout.
     */
    suspend fun clearWithin(timeoutMs: Long): Boolean = withTimeoutOrNull(timeoutMs) {
        withContext(writeDispatcher) { runCatchingCancellable { sessionStore.clear() } }
    }?.isSuccess == true
}
