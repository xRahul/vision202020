package `in`.rahulja.vision202020.widget

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.app.appContainer
import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.settings.STRICT_SAFE_PREFERENCES
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.strictSafeOnError
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.service.VisionTimerService
import `in`.rahulja.vision202020.service.runCatchingCancellable
import `in`.rahulja.vision202020.ui.breakui.BreakLauncher
import `in`.rahulja.vision202020.ui.main.MainActivity
import `in`.rahulja.vision202020.ui.text.TimerPresentation
import `in`.rahulja.vision202020.ui.theme.VisionGlanceColorProviders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.withTimeoutOrNull

class VisionGlanceWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, LARGE))

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = context.appContainer()
        val prefsFlow = container.preferencesRepository.preferencesFlow
        // Read the real strict flag up front so the first composition never assumes non-strict.
        // Use first() with timeout to avoid blocking provideGlance indefinitely (ANR risk on slow DataStore).
        val initialPrefs = runCatchingCancellable<UserPreferences> {
            withTimeoutOrNull(500L) { prefsFlow.first() } ?: STRICT_SAFE_PREFERENCES
        }.getOrDefault(STRICT_SAFE_PREFERENCES)
        // Composition needs a value: on read failure emit safe strict prefs (never non-strict defaults).
        val safePrefsFlow = prefsFlow.strictSafeOnError(onError = { exception ->
            Log.w(TAG, "Preferences read failed; using strict defaults", exception)
        })

        // Hoisted out of composition (lint): sample at the service's widget-update interval
        // so in-composition collection cannot recompose on every 1s tick.
        val sampledStatus = container.timerStateStore.state.sample(VisionTimerService.WIDGET_UPDATE_INTERVAL_MS)
        val initialStatus = container.timerStateStore.state.value
        provideContent {
            val status by sampledStatus.collectAsState(initial = initialStatus)
            val prefs by safePrefsFlow.collectAsState(initial = initialPrefs)
            val strictMode = prefs.strictMode
            // Strict mode: a tap during a break must not skip, so it opens the break screen instead.
            val buttonAction = if (
                BreakActionPolicy.tapAction(strictMode, status) == BreakActionPolicy.TapAction.OPEN_BREAK_SCREEN
            ) {
                actionStartActivity(BreakLauncher.intent(context))
            } else {
                actionRunCallback<WidgetToggleActionCallback>()
            }
            val showTitleRow = LocalSize.current.height >= LARGE.height
            GlanceTheme(colors = VisionGlanceColorProviders) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .appWidgetBackground()
                        .background(GlanceTheme.colors.widgetBackground)
                        .cornerRadius(16.dp)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (showTitleRow) {
                        Text(
                            text = context.getString(R.string.widget_title),
                            modifier = GlanceModifier.clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        Spacer(modifier = GlanceModifier.height(4.dp))
                    }
                    Text(
                        text = TimerPresentation.title(context, status),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.height(8.dp))
                    Button(
                        text = TimerPresentation.actionLabel(context, status, strictMode),
                        onClick = buttonAction
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "VisionGlanceWidget"
        val SMALL = DpSize(110.dp, 70.dp)
        val LARGE = DpSize(180.dp, 110.dp)
    }
}

class WidgetToggleActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        if (!context.appContainer().timerCommands.toggle()) notifyToggleDenied(context)
    }
}

internal fun notifyToggleDenied(context: Context) {
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(context, R.string.widget_toggle_unavailable, Toast.LENGTH_LONG).show()
    }
}
