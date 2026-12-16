package `in`.rahulja.vision202020.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.IBinder
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import `in`.rahulja.vision202020.VisionApplication
import `in`.rahulja.vision202020.app.appContainer
import `in`.rahulja.vision202020.domain.settings.STRICT_SAFE_PREFERENCES
import `in`.rahulja.vision202020.domain.timer.TimerStateStore
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.platform.notification.NotificationChannels
import `in`.rahulja.vision202020.platform.notification.NotificationHelper
import `in`.rahulja.vision202020.platform.overlay.OverlayManager
import `in`.rahulja.vision202020.platform.sound.SoundAlertHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin Android adapter for the timer service: lifecycle, intent-action mapping and
 * foreground-service calls only. All session, restore, ticker, persistence and
 * delivery logic lives in [TimerSessionController] and its collaborators.
 * The class name/package are manifest-declared and must not change.
 */
class VisionTimerService : Service() {

    internal lateinit var controller: TimerSessionController
        private set

    // Test seams may be set before onCreate (Robolectric buildService().get()): stage
    // them here and hand them to the controller when it is created.
    private var pendingBeforeRestoreLoad: (suspend () -> Unit)? = null
    private var pendingBeforeRestorePreferences: (suspend () -> Unit)? = null
    private var pendingRestoreJob: Job? = null

    /** Test seam forwarded to the controller: lets a test hold the restore open. */
    @VisibleForTesting
    internal var beforeRestoreLoad: (suspend () -> Unit)?
        get() = if (::controller.isInitialized) controller.beforeRestoreLoad else pendingBeforeRestoreLoad
        set(value) {
            pendingBeforeRestoreLoad = value
            if (::controller.isInitialized) controller.beforeRestoreLoad = value
        }

    /** Test seam forwarded to the controller. */
    @VisibleForTesting
    internal var beforeRestorePreferences: (suspend () -> Unit)?
        get() =
            if (::controller.isInitialized) controller.beforeRestorePreferences else pendingBeforeRestorePreferences
        set(value) {
            pendingBeforeRestorePreferences = value
            if (::controller.isInitialized) controller.beforeRestorePreferences = value
        }

    /** The in-flight (or finished) restore decision, owned by the controller. */
    internal var restoreJob: Job?
        get() = if (::controller.isInitialized) controller.restoreJob else pendingRestoreJob
        set(value) {
            pendingRestoreJob = value
            if (::controller.isInitialized) controller.restoreJob = value
        }

    internal val overlayManager: OverlayManager
        get() = controller.overlayManager

    /** Read-only state for observers (UI, tile, widget, overlay). */
    internal lateinit var timerStateStore: TimerStateStore
        private set

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        // Channels are created once in VisionApplication.onCreate, which always runs first.
        val container = appContainer()
        val overlayManager = OverlayManager(this)
        controller = TimerSessionController(
            service = this,
            engine = container.newEngine(STRICT_SAFE_PREFERENCES),
            sessionStore = container.sessionStore,
            preferencesRepository = container.preferencesRepository,
            overlayManager = overlayManager,
            soundAlertHelper = SoundAlertHelper(this),
            notificationHelper = NotificationHelper(this),
            timerStateMutator = container.timerStateMutator,
            applicationScope = (application as VisionApplication).applicationScope
        )
        timerStateStore = container.timerStateStore
        controller.beforeRestoreLoad = pendingBeforeRestoreLoad
        controller.beforeRestorePreferences = pendingBeforeRestorePreferences
        controller.restoreJob = pendingRestoreJob
        controller.start()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayManager.onConfigurationChanged(newConfig)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = controller.handleCommand(intent)

    /** Tile/widget toggle, resolved against the restored state. Never destroys an active session by accident. */
    internal fun resolveToggle() = controller.resolveToggle()

    /** Unlocked mid-break: the overlay takes over from the lock-screen notification. */
    internal fun onUserPresent() = controller.onUserPresent()

    override fun onDestroy() {
        if (::controller.isInitialized) controller.destroy()
        // Shared state (notifications, singleton Idle) only when this instance is the
        // active one, so a stale instance cannot cancel a replacement's notifications.
        if (activeInstance === this) {
            val notificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            notificationManager?.cancel(NotificationChannels.TIMER_ID)
            notificationManager?.cancel(NotificationChannels.BREAK_ID)
            if (::controller.isInitialized) controller.timerStateMutator.updateStatus(TimerStatus.Idle)
            activeInstance = null
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "in.rahulja.vision202020.action.START"
        const val ACTION_RESTORE = "in.rahulja.vision202020.action.RESTORE"
        const val ACTION_PAUSE = "in.rahulja.vision202020.action.PAUSE"
        const val ACTION_RESUME = "in.rahulja.vision202020.action.RESUME"
        const val ACTION_RESET = "in.rahulja.vision202020.action.RESET"
        const val ACTION_STOP = "in.rahulja.vision202020.action.STOP"
        const val ACTION_SNOOZE = "in.rahulja.vision202020.action.SNOOZE"
        const val ACTION_TRIGGER_BREAK = "in.rahulja.vision202020.action.TRIGGER_BREAK"
        const val ACTION_COMPLETE_BREAK = "in.rahulja.vision202020.action.COMPLETE_BREAK"
        const val ACTION_TOGGLE = "in.rahulja.vision202020.action.TOGGLE"

        /** Set by the break screen after the hold or accessibility confirm; strict mode requires it to complete a break. */
        const val EXTRA_FROM_BREAK_UI = "in.rahulja.vision202020.extra.FROM_BREAK_UI"

        private const val TAG = "VisionTimerService"

        const val WIDGET_UPDATE_INTERVAL_MS = 5000L

        @Volatile private var activeInstance: VisionTimerService? = null

        // Compatibility accessor for the process-wide store owned by the application
        // container. Production components read the container store directly; this
        // remains for service tests and any pre-container-order access.
        private val bootstrapTimerStateStore = TimerStateStoreImpl()
        private val sharedTimerStateStore: TimerStateStoreImpl
            get() = VisionApplication.instance?.timerStateStoreImpl ?: bootstrapTimerStateStore
        val timerStatus: StateFlow<TimerStatus>
            get() = sharedTimerStateStore.state

        /** Test-only: directly set the timer state (bypasses engine). */
        @VisibleForTesting
        fun setTimerStateForTest(status: TimerStatus) {
            sharedTimerStateStore.updateStatus(status)
        }

        fun start(context: Context) = send(context, ACTION_START)

        fun restore(context: Context) = send(context, ACTION_RESTORE)

        fun pause(context: Context) = send(context, ACTION_PAUSE)

        fun resume(context: Context) = send(context, ACTION_RESUME)

        fun reset(context: Context) = send(context, ACTION_RESET)

        fun stop(context: Context) = send(context, ACTION_STOP)

        fun triggerBreak(context: Context) = send(context, ACTION_TRIGGER_BREAK)

        fun completeBreak(context: Context, fromBreakUi: Boolean = false) =
            send(context, ACTION_COMPLETE_BREAK) { putExtra(EXTRA_FROM_BREAK_UI, fromBreakUi) }

        fun snooze(context: Context) = send(context, ACTION_SNOOZE)

        /** QS tile / widget toggle. The service resolves it after restore, so it acts on the restored session. */
        fun toggle(context: Context): Boolean = send(context, ACTION_TOGGLE)

        /** Returns false when Android denies the foreground-service start (e.g. background start restrictions). */
        private fun send(context: Context, action: String, extras: Intent.() -> Unit = {}): Boolean {
            val intent = Intent(context, VisionTimerService::class.java).apply {
                this.action = action
                extras()
            }
            return try {
                // Works from the tile/widget while the app is in the background.
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException (API 31+) is a subclass.
                Log.w(TAG, "Foreground service start denied for $action", e)
                false
            }
        }
    }
}
