package `in`.rahulja.vision202020.tile

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.data.PreferencesRepositoryImpl
import `in`.rahulja.vision202020.data.dataStore
import `in`.rahulja.vision202020.domain.TimerStatus
import `in`.rahulja.vision202020.service.NotificationHelper
import `in`.rahulja.vision202020.service.VisionTimerService
import `in`.rahulja.vision202020.service.runCatchingCancellable
import `in`.rahulja.vision202020.ui.breakui.BreakLauncher
import `in`.rahulja.vision202020.ui.main.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

open class VisionTileService : TileService() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var observerJob: Job? = null
    private var lastState: Int? = null
    private var lastSubtitle: String? = null
    private var strictJob: Job? = null

    /** Latest strict-mode preference, collected while the tile is listening. */
    internal var strictMode = true

    override fun onStartListening() {
        super.onStartListening()
        // Eagerly populate strict mode from prefs so onClick() sees it even if the flow
        // hasn't emitted yet (race on first tap after reboot).
        serviceScope.launch {
            runCatchingCancellable {
                PreferencesRepositoryImpl(applicationContext.dataStore)
                    .preferencesFlow
                    .first()
                    .let { strictMode = it.strictMode }
            }.onFailure { Log.w(TAG, "Preferences read failed; keeping last known strict mode", it) }
        }
        observerJob?.cancel()
        observerJob = serviceScope.launch {
            VisionTimerService.timerStatus.collect { status ->
                updateTile(status)
            }
        }
        strictJob?.cancel()
        strictJob = serviceScope.launch {
            runCatchingCancellable {
                PreferencesRepositoryImpl(applicationContext.dataStore).preferencesFlow
                    .map { it.strictMode }
                    .distinctUntilChanged()
                    .collect { strictMode = it }
            }.onFailure { Log.w(TAG, "Preferences read failed; keeping last known strict mode", it) }
        }
    }

    override fun onStopListening() {
        observerJob?.cancel()
        strictJob?.cancel()
        lastState = null
        lastSubtitle = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (strictMode && VisionTimerService.timerStatus.value is TimerStatus.RestBreak) {
            // Strict mode: a tap must not skip. The break screen owns the hold-to-skip.
            val openBreak = Runnable { launchActivityInternal(BreakLauncher.intent(this@VisionTileService)) }
            if (isDeviceLockedInternal()) runUnlockedInternal(openBreak) else openBreak.run()
            return
        }
        if (!VisionTimerService.toggle(applicationContext)) {
            // Foreground service start denied: update tile to INACTIVE immediately, then open MainActivity.
            qsTile?.apply {
                state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    subtitle = getString(R.string.tile_tap_to_start)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    contentDescription = getString(R.string.tile_tap_to_start)
                }
                updateTile()
            }
            openMainActivity()
        }
    }

    /** Fallback when the foreground-service start is denied: let the user act from the app. */
    private fun openMainActivity() {
        launchActivityInternal(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Check if device is locked (keyguard showing). Overridable for testing. */
    protected open fun isDeviceLockedInternal(): Boolean {
        val km = getSystemService(KeyguardManager::class.java)
        return km.isKeyguardLocked
    }

    /** Run action after unlocking if needed. Overridable for testing. */
    protected open fun runUnlockedInternal(action: Runnable) {
        // In production, just run the action. Tests can override.
        action.run()
    }

    /** Launch activity and collapse QS. Overridable for testing. */
    protected open fun launchActivityInternal(intent: Intent) {
        collapseAndStart(intent)
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // Intent overload only runs below API 34.
    private fun collapseAndStart(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun updateTile(status: TimerStatus) {
        applyStatus(qsTile ?: return, status)
    }

    internal fun applyStatus(tile: Tile, status: TimerStatus) {
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_vision)
        val (state, subtitle) = mapStatusToTileState(this, status)
        if (state != lastState || subtitle != lastSubtitle) {
            lastState = state
            lastSubtitle = subtitle
            tile.state = state
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = subtitle
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                tile.stateDescription = subtitle
            }
            // Set contentDescription for TalkBack accessibility
            tile.contentDescription = subtitle
            tile.updateTile()
        }
    }

    companion object {
        private const val TAG = "VisionTileService"

        fun mapStatusToTileState(context: Context, status: TimerStatus): Pair<Int, String> = when (status) {
            is TimerStatus.Idle -> Pair(
                Tile.STATE_INACTIVE,
                context.getString(R.string.tile_tap_to_start)
            )

            is TimerStatus.Working -> {
                val formatted = NotificationHelper.formatTime(status.remainingSeconds)
                if (status.isScreenPaused) {
                    Pair(Tile.STATE_INACTIVE, context.getString(R.string.tile_paused, formatted))
                } else {
                    Pair(Tile.STATE_ACTIVE, context.getString(R.string.tile_left, formatted))
                }
            }

            is TimerStatus.RestBreak -> Pair(
                Tile.STATE_ACTIVE,
                context.getString(R.string.tile_rest, status.remainingSeconds)
            )

            is TimerStatus.Snoozed -> Pair(
                Tile.STATE_ACTIVE,
                context.getString(
                    R.string.tile_snoozed,
                    NotificationHelper.formatTime(status.remainingSeconds)
                )
            )
        }
    }
}
