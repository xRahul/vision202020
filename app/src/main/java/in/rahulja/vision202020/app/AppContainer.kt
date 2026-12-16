package `in`.rahulja.vision202020.app

import android.content.Context
import android.os.SystemClock
import `in`.rahulja.vision202020.VisionApplication
import `in`.rahulja.vision202020.data.preferences.DataStorePreferencesRepository
import `in`.rahulja.vision202020.data.preferences.dataStore
import `in`.rahulja.vision202020.data.session.DataStoreSessionStore
import `in`.rahulja.vision202020.data.session.sessionDataStore
import `in`.rahulja.vision202020.domain.port.TimerCommands
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.STRICT_SAFE_PREFERENCES
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStateMutator
import `in`.rahulja.vision202020.domain.timer.TimerStateStore
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import `in`.rahulja.vision202020.service.ServiceTimerCommands

/**
 * Manual dependency-injection composition root (held by [VisionApplication]).
 * Wires repositories, the shared timer-state store, the monotonic clock and the
 * timer-command gateway. Tests construct it directly with fakes — no DI framework.
 */
class AppContainer(
    val preferencesRepository: PreferencesRepository,
    val sessionStore: DataStoreSessionStore,
    val timerStateStoreImpl: TimerStateStoreImpl,
    val clock: () -> Long,
    val timerCommands: TimerCommands
) {
    constructor(context: Context, timerStateStoreImpl: TimerStateStoreImpl) : this(
        preferencesRepository = DataStorePreferencesRepository(context.applicationContext.dataStore),
        sessionStore = DataStoreSessionStore(context.applicationContext.sessionDataStore),
        timerStateStoreImpl = timerStateStoreImpl,
        clock = { SystemClock.elapsedRealtime() },
        timerCommands = ServiceTimerCommands(context.applicationContext)
    )

    /** Read-only timer state for observers (UI, tile, widget, overlay). */
    val timerStateStore: TimerStateStore get() = timerStateStoreImpl

    /** Write-only timer state mutator, held by the timer service only. */
    val timerStateMutator: TimerStateMutator get() = timerStateStoreImpl

    fun newEngine(initialPreferences: UserPreferences = STRICT_SAFE_PREFERENCES): VisionTimerEngine =
        VisionTimerEngine(initialPreferences, timeProvider = clock)
}

/** The process container owned by the application. */
fun Context.appContainer(): AppContainer = (applicationContext as VisionApplication).container
