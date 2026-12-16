package `in`.rahulja.vision202020.ui.main

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.rahulja.vision202020.app.appContainer
import `in`.rahulja.vision202020.platform.sound.SoundAlertHelper
import `in`.rahulja.vision202020.ui.settings.SettingsActions
import `in`.rahulja.vision202020.ui.settings.SettingsScreen
import `in`.rahulja.vision202020.ui.theme.VisionTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels(
        factoryProducer = {
            object : ViewModelProvider.Factory {
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    val container = appContainer()
                    return MainViewModel(
                        container.preferencesRepository,
                        container.timerStateStore,
                        container.timerCommands
                    ) as T
                }
            }
        }
    )

    private var permissionState by mutableStateOf(PermissionState(false, true, true, true, true))
    private var isSettingsOpen by mutableStateOf(false)
    private var notificationRequestedBefore = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        refreshPermissionStates()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val status = uiState.status
            val preferences = uiState.preferences

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { isGranted ->
                refreshPermissionStates()
                if (shouldOpenNotificationSettings(isGranted, shouldShowNotificationRationale())) {
                    startSettingsWithFallback(appNotificationSettingsIntent(this))
                }
            }

            BackHandler(enabled = isSettingsOpen) {
                isSettingsOpen = false
            }

            VisionTheme(appTheme = preferences.appTheme) {
                if (isSettingsOpen) {
                    SettingsScreen(
                        preferences = preferences,
                        actions = SettingsActions(
                            onWorkDurationChanged = { viewModel.setWorkDuration(it) },
                            onRestDurationChanged = { viewModel.setRestDuration(it) },
                            onNaturalBreakChanged = { viewModel.setNaturalBreakMinutes(it) },
                            onSnoozeChanged = { viewModel.setSnoozeMinutes(it) },
                            onEnforcementModeChanged = { viewModel.setEnforcementMode(it) },
                            onStrictModeChanged = { viewModel.setStrictMode(it) },
                            onSoundChanged = { viewModel.setSoundEnabled(it) },
                            onVibrationIntensityChanged = { viewModel.setVibrationIntensity(it) },
                            onVibrationPreview = { SoundAlertHelper.previewVibration(this, it) },
                            onStartOnBootChanged = { viewModel.setStartOnBoot(it) },
                            onLongBreaksEnabledChanged = { viewModel.setLongBreaksEnabled(it) },
                            onLongBreakIntervalChanged = { viewModel.setLongBreakIntervalCycles(it) },
                            onLongBreakDurationChanged = { viewModel.setLongBreakDurationMinutes(it) },
                            onBreakSuggestionsChanged = { viewModel.setBreakSuggestionsEnabled(it) },
                            onAppThemeChanged = { viewModel.setAppTheme(it) },
                            onBack = { isSettingsOpen = false },
                            preferencesErrorEvents = viewModel.preferencesErrorEvents
                        )
                    )
                } else {
                    MainScreen(
                        status = status,
                        preferences = preferences,
                        hasOverlayPermission = permissionState.overlay,
                        hasNotificationPermission = permissionState.notifications,
                        showFullScreenIntentCard = !permissionState.fullScreenIntent,
                        showBreakChannelCard = !permissionState.breakChannelEnabled,
                        showBatteryCard = !permissionState.ignoringBatteryOptimizations,
                        onStart = viewModel::startTimer,
                        onPause = viewModel::pauseTimer,
                        onResume = viewModel::resumeTimer,
                        onReset = viewModel::resetTimer,
                        onStop = viewModel::stopTimer,
                        onTriggerBreak = viewModel::triggerBreak,
                        onOpenSettings = { isSettingsOpen = true },
                        onRequestOverlayPermission = { refreshPermissionStates() },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                notificationRequestedBefore && !shouldShowNotificationRationale()
                            ) {
                                startSettingsWithFallback(appNotificationSettingsIntent(this))
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationRequestedBefore = true
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                // Pre-13: notifications are blocked in system settings only.
                                startSettingsWithFallback(appNotificationSettingsIntent(this))
                            }
                        },
                        onRequestFullScreenIntent = { refreshPermissionStates() },
                        onOpenBreakChannelSettings = { startSettingsWithFallback(breakChannelSettingsIntent(this)) },
                        onRequestBatteryExemption = { startSettingsWithFallback(batterySettingsIntent()) }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStates()
    }

    private fun shouldShowNotificationRationale(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS)

    private fun refreshPermissionStates() {
        permissionState = readPermissionState(this)
    }
}
