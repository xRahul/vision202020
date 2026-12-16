package `in`.rahulja.vision202020.app

import android.app.Service
import android.content.Context
import android.os.SystemClock
import `in`.rahulja.vision202020.VisionApplication
import `in`.rahulja.vision202020.data.preferences.DataStorePreferencesRepository
import `in`.rahulja.vision202020.data.preferences.dataStore
import `in`.rahulja.vision202020.data.session.DataStoreSessionStore
import `in`.rahulja.vision202020.data.session.currentBootCount
import `in`.rahulja.vision202020.data.session.sessionDataStore
import `in`.rahulja.vision202020.domain.port.KeyguardState
import `in`.rahulja.vision202020.domain.port.SessionRepository
import `in`.rahulja.vision202020.domain.port.TimerCommands
import `in`.rahulja.vision202020.domain.port.VibrationPlayer
import `in`.rahulja.vision202020.domain.port.WidgetUpdater
import `in`.rahulja.vision202020.domain.session.SessionWriteLane
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.STRICT_SAFE_PREFERENCES
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStateMutator
import `in`.rahulja.vision202020.domain.timer.TimerStateStore
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import `in`.rahulja.vision202020.platform.device.AndroidKeyguardState
import `in`.rahulja.vision202020.platform.notification.NotificationHelper
import `in`.rahulja.vision202020.platform.overlay.OverlayManager
import `in`.rahulja.vision202020.platform.overlay.OverlayViewFactory
import `in`.rahulja.vision202020.platform.sound.AndroidVibrationPlayer
import `in`.rahulja.vision202020.platform.sound.ToneSoundPlayer
import `in`.rahulja.vision202020.service.AndroidTimerServiceHost
import `in`.rahulja.vision202020.service.BreakDeliveryCoordinator
import `in`.rahulja.vision202020.service.ScreenStateReceiver
import `in`.rahulja.vision202020.service.ServiceTimerCommands
import `in`.rahulja.vision202020.service.SessionRestorer
import `in`.rahulja.vision202020.service.SnapshotWriter
import `in`.rahulja.vision202020.service.TickerController
import `in`.rahulja.vision202020.service.TimerSessionController
import `in`.rahulja.vision202020.ui.overlay.createBreakOverlayView
import `in`.rahulja.vision202020.widget.GlanceWidgetUpdater
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Manual dependency-injection composition root (held by [VisionApplication]).
 * Wires repositories, the shared timer-state store, monotonic clock, timer-command gateway,
 * platform adapters, and the service session controller/delivery graph. No DI framework.
 */
class AppContainer(context: Context, private val timerStateStoreImpl: TimerStateStoreImpl, val applicationScope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val dataStoreSessionStore = DataStoreSessionStore(appContext.sessionDataStore)

    val preferencesRepository: PreferencesRepository = DataStorePreferencesRepository(appContext.dataStore)
    val sessionStore: SessionRepository get() = dataStoreSessionStore
    val clock: () -> Long = { SystemClock.elapsedRealtime() }
    val appNavigation: AppNavigation = AppNavigation(appContext)
    val notificationHelper: NotificationHelper = NotificationHelper(appContext, appNavigation)
    val timerCommands: TimerCommands = ServiceTimerCommands(appContext)
    val vibrationPlayer: VibrationPlayer = AndroidVibrationPlayer(appContext)
    val keyguardState: KeyguardState = AndroidKeyguardState(appContext)
    val widgetUpdater: WidgetUpdater = GlanceWidgetUpdater(appContext)
    private val overlayViewFactory = OverlayViewFactory { ctx, lifecycleOwner, savedStateOwner, state, onSkip, onSnooze ->
        createBreakOverlayView(ctx, lifecycleOwner, savedStateOwner, state, onSkip, onSnooze)
    }
    private val bootCountProvider: () -> Int = { appContext.currentBootCount() }

    /** Read-only timer state for observers (UI, tile, widget, overlay). */
    val timerStateStore: TimerStateStore get() = timerStateStoreImpl

    /** Write-only timer state mutator, held by the timer service only. */
    val timerStateMutator: TimerStateMutator get() = timerStateStoreImpl

    fun newEngine(initialPreferences: UserPreferences = STRICT_SAFE_PREFERENCES): VisionTimerEngine =
        VisionTimerEngine(initialPreferences, timeProvider = clock)

    fun previewVibration(intensity: `in`.rahulja.vision202020.domain.settings.VibrationIntensity) {
        vibrationPlayer.preview(intensity)
    }

    /** Removes the session key that used to live in the shared preferences file. */
    suspend fun clearLegacySession() {
        dataStoreSessionStore.clearLegacy(appContext.dataStore)
    }

    /**
     * Builds the service-scoped controller graph. `VisionTimerService.onCreate` calls this once;
     * all platform adapters and delivery ports are wired here, not inside the service.
     */
    fun newTimerSessionController(
        service: Service,
        serviceScope: CoroutineScope,
        writeDispatcher: CoroutineDispatcher = SessionWriteLane.dispatcher
    ): TimerSessionController {
        val engine = newEngine(STRICT_SAFE_PREFERENCES)
        val ticker = TickerController(serviceScope, engine)
        val snapshotWriter = SnapshotWriter(engine, sessionStore, applicationScope, bootCountProvider, writeDispatcher)
        val restorer = SessionRestorer(sessionStore, preferencesRepository, bootCountProvider, clock)
        val overlay = OverlayManager(service, overlayViewFactory)
        // Per-service player: destroy() releases ToneGenerator, so the next service start needs a fresh one.
        val soundPlayer = ToneSoundPlayer()
        var controllerRef: TimerSessionController? = null
        val delivery = BreakDeliveryCoordinator(
            notifications = notificationHelper,
            overlay = overlay,
            keyguardState = keyguardState,
            soundPlayer = soundPlayer,
            vibrationPlayer = vibrationPlayer,
            widgetUpdater = widgetUpdater,
            engine = engine,
            ticker = ticker,
            applicationScope = applicationScope,
            currentPrefs = { controllerRef!!.currentPrefs },
            sessionStopped = { controllerRef!!.sessionStopped },
            completeBreakFromUi = { controllerRef!!.completeBreakFromUiForDelivery() },
            uptimeMs = { SystemClock.uptimeMillis() }
        )
        val controller = TimerSessionController(
            engine = engine,
            preferencesRepository = preferencesRepository,
            delivery = delivery,
            ticker = ticker,
            snapshotWriter = snapshotWriter,
            restorer = restorer,
            host = AndroidTimerServiceHost(service, notificationHelper),
            screenStateSource = ScreenStateReceiver(service),
            timerStateMutator = timerStateMutator,
            soundPlayer = soundPlayer,
            vibrationPlayer = vibrationPlayer,
            serviceScope = serviceScope,
            logWarning = { message, error ->
                if (error != null) {
                    android.util.Log.w("TimerSessionController", message, error)
                } else {
                    android.util.Log.w("TimerSessionController", message)
                }
            }
        )
        controllerRef = controller
        return controller
    }
}

/** The process container owned by the application. */
fun Context.appContainer(): AppContainer = (applicationContext as VisionApplication).container
