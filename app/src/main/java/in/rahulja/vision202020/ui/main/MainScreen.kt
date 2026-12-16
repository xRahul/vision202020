package `in`.rahulja.vision202020.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.ui.components.PermissionGateCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    status: TimerStatus,
    preferences: UserPreferences,
    hasOverlayPermission: Boolean,
    hasNotificationPermission: Boolean,
    showFullScreenIntentCard: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReset: () -> Unit,
    onStop: () -> Unit,
    onTriggerBreak: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestFullScreenIntent: () -> Unit,
    modifier: Modifier = Modifier,
    showBreakChannelCard: Boolean = false,
    showBatteryCard: Boolean = false,
    onOpenBreakChannelSettings: () -> Unit = {},
    onRequestBatteryExemption: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            if (maxWidth > maxHeight) {
                TimerContent(
                    maxHeight = maxHeight,
                    isLandscape = true,
                    status = status,
                    preferences = preferences,
                    hasOverlayPermission = hasOverlayPermission,
                    hasNotificationPermission = hasNotificationPermission,
                    showFullScreenIntentCard = showFullScreenIntentCard,
                    showBreakChannelCard = showBreakChannelCard,
                    showBatteryCard = showBatteryCard,
                    onOpenBreakChannelSettings = onOpenBreakChannelSettings,
                    onRequestBatteryExemption = onRequestBatteryExemption,
                    outerSize = 190.dp,
                    indicatorSize = 170.dp,
                    timeTextSize = 36.sp,
                    onStart = onStart,
                    onPause = onPause,
                    onResume = onResume,
                    onReset = onReset,
                    onStop = onStop,
                    onTriggerBreak = onTriggerBreak,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestFullScreenIntent = onRequestFullScreenIntent
                )
            } else {
                TimerContent(
                    maxHeight = maxHeight,
                    isLandscape = false,
                    status = status,
                    preferences = preferences,
                    hasOverlayPermission = hasOverlayPermission,
                    hasNotificationPermission = hasNotificationPermission,
                    showFullScreenIntentCard = showFullScreenIntentCard,
                    showBreakChannelCard = showBreakChannelCard,
                    showBatteryCard = showBatteryCard,
                    onOpenBreakChannelSettings = onOpenBreakChannelSettings,
                    onRequestBatteryExemption = onRequestBatteryExemption,
                    outerSize = 240.dp,
                    indicatorSize = 220.dp,
                    timeTextSize = 46.sp,
                    onStart = onStart,
                    onPause = onPause,
                    onResume = onResume,
                    onReset = onReset,
                    onStop = onStop,
                    onTriggerBreak = onTriggerBreak,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestFullScreenIntent = onRequestFullScreenIntent
                )
            }
        }
    }
}

@Composable
private fun TimerContent(
    maxHeight: Dp,
    isLandscape: Boolean,
    status: TimerStatus,
    preferences: UserPreferences,
    hasOverlayPermission: Boolean,
    hasNotificationPermission: Boolean,
    showFullScreenIntentCard: Boolean,
    showBreakChannelCard: Boolean,
    showBatteryCard: Boolean,
    onOpenBreakChannelSettings: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    outerSize: Dp,
    indicatorSize: Dp,
    timeTextSize: TextUnit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReset: () -> Unit,
    onStop: () -> Unit,
    onTriggerBreak: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestFullScreenIntent: () -> Unit,
    modifier: Modifier = Modifier
) {
    val permissionGate: @Composable () -> Unit = {
        PermissionGateCard(
            hasOverlayPermission = hasOverlayPermission,
            showOverlayCard = preferences.enforcementMode == EnforcementMode.BLOCKER_OVERLAY,
            hasNotificationPermission = hasNotificationPermission,
            showFullScreenIntentCard = showFullScreenIntentCard,
            onRequestOverlayPermission = onRequestOverlayPermission,
            onRequestNotificationPermission = onRequestNotificationPermission,
            onRequestFullScreenIntent = onRequestFullScreenIntent,
            showBreakChannelCard = showBreakChannelCard,
            showBatteryCard = showBatteryCard,
            onOpenBreakChannelSettings = onOpenBreakChannelSettings,
            onRequestBatteryExemption = onRequestBatteryExemption
        )
    }
    val timerCircle: @Composable () -> Unit = {
        TimerProgressCircle(
            status = status,
            preferences = preferences,
            outerSize = outerSize,
            indicatorSize = indicatorSize,
            timeTextSize = timeTextSize
        )
    }
    val controls: @Composable () -> Unit = {
        TimerActionControls(
            status = status,
            onStart = onStart,
            onPause = onPause,
            onResume = onResume,
            onReset = onReset,
            onStop = onStop,
            onTriggerBreak = onTriggerBreak
        )
    }

    if (isLandscape) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .verticalScroll(rememberScrollState())
                .defaultMinSize(minHeight = maxHeight)
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                ModeBadge()
                Spacer(modifier = Modifier.height(12.dp))
                timerCircle()
            }
            Column(
                modifier = Modifier
                    .weight(1.2f)
                    .padding(start = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                permissionGate()
                Spacer(modifier = Modifier.height(12.dp))
                controls()
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxHeight()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .defaultMinSize(minHeight = maxHeight)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            permissionGate()
            Spacer(modifier = Modifier.height(8.dp))
            ModeBadge()
            Spacer(modifier = Modifier.height(16.dp))
            timerCircle()
            Spacer(modifier = Modifier.height(16.dp))
            controls()
        }
    }
}
