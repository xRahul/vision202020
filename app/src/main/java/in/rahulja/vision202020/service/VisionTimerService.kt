package `in`.rahulja.vision202020.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.IBinder
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import `in`.rahulja.vision202020.app.appContainer
import `in`.rahulja.vision202020.domain.port.NotificationChannels
import `in`.rahulja.vision202020.domain.port.TimerServiceActions
import `in`.rahulja.vision202020.domain.timer.TimerStateStore
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob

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

    /** Read-only state for observers (UI, tile, widget, overlay). */
    internal lateinit var timerStateStore: TimerStateStore
        private set

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        // Channels are created once in VisionApplication.onCreate, which always runs first.
        val container = appContainer()
        val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        controller = container.newTimerSessionController(
            service = this,
            serviceScope = serviceScope
        )
        timerStateStore = container.timerStateStore
        controller.beforeRestoreLoad = pendingBeforeRestoreLoad
        controller.beforeRestorePreferences = pendingBeforeRestorePreferences
        controller.restoreJob = pendingRestoreJob
        controller.start()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller.onConfigurationChanged()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = controller.handleCommand(
            action = intent?.action,
            fromBreakUi = intent?.getBooleanExtra(TimerServiceActions.EXTRA_FROM_BREAK_UI, false) ?: false
        )
        return when (result) {
            ServiceCommandResult.START_STICKY -> START_STICKY
            ServiceCommandResult.START_NOT_STICKY -> START_NOT_STICKY
        }
    }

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
        const val ACTION_START = TimerServiceActions.START
        const val ACTION_RESTORE = TimerServiceActions.RESTORE
        const val ACTION_PAUSE = TimerServiceActions.PAUSE
        const val ACTION_RESUME = TimerServiceActions.RESUME
        const val ACTION_RESET = TimerServiceActions.RESET
        const val ACTION_STOP = TimerServiceActions.STOP
        const val ACTION_SNOOZE = TimerServiceActions.SNOOZE
        const val ACTION_TRIGGER_BREAK = TimerServiceActions.TRIGGER_BREAK
        const val ACTION_COMPLETE_BREAK = TimerServiceActions.COMPLETE_BREAK
        const val ACTION_TOGGLE = TimerServiceActions.TOGGLE

        /** Set by the break screen after the hold or accessibility confirm; strict mode requires it to complete a break. */
        const val EXTRA_FROM_BREAK_UI = TimerServiceActions.EXTRA_FROM_BREAK_UI

        const val WIDGET_UPDATE_INTERVAL_MS = 5_000L

        @Volatile private var activeInstance: VisionTimerService? = null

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
        private fun send(context: Context, action: String, extras: Intent.() -> Unit = {}): Boolean = try {
            // Works from the tile/widget while the app is in the background.
            ContextCompat.startForegroundService(
                context,
                Intent(context, VisionTimerService::class.java).apply {
                    this.action = action
                    extras()
                }
            )
            true
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+) is a subclass.
            false
        }
    }
}
