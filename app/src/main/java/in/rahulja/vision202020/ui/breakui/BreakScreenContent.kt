package `in`.rahulja.vision202020.ui.breakui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import `in`.rahulja.vision202020.domain.timer.BreakKind

/** Strict mode requires an actual two-second hold, not a platform long-press (~500 ms). */
const val HOLD_TO_SKIP_MS = 2000L

@Composable
fun BreakScreenContent(
    remainingSeconds: Int,
    onSkip: () -> Unit,
    onSnooze: () -> Unit,
    modifier: Modifier = Modifier,
    totalSeconds: Int = 20,
    strictMode: Boolean = false,
    snoozeMinutes: Int = 5,
    kind: BreakKind = BreakKind.SHORT,
    suggestionTitle: String? = null,
    suggestionText: String? = null,
    showSuggestion: Boolean = true
) {
    val infiniteTransition = rememberInfiniteTransition(label = "breathing")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val progress = (remainingSeconds.toFloat() / totalSeconds.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    var isHoldingToSkip by remember { mutableStateOf(false) }

    val backgroundModifier = Modifier.background(
        if (MaterialTheme.colorScheme.background == Color.Black) {
            SolidColor(Color.Black)
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF0F172A).copy(alpha = 0.95f),
                    Color(0xFF020617).copy(alpha = 0.98f)
                )
            )
        }
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(backgroundModifier),
        contentAlignment = Alignment.Center
    ) {
        val isLandscape = maxWidth > maxHeight

        if (isLandscape) {
            BreakScreenLandscapeContent(
                maxHeight = maxHeight,
                scale = scale,
                progress = progress,
                remainingSeconds = remainingSeconds,
                strictMode = strictMode,
                snoozeMinutes = snoozeMinutes,
                kind = kind,
                suggestionTitle = suggestionTitle,
                suggestionText = suggestionText,
                showSuggestion = showSuggestion,
                isHoldingToSkip = isHoldingToSkip,
                onHoldingChanged = { isHoldingToSkip = it },
                onSkip = onSkip,
                onSnooze = onSnooze
            )
        } else {
            BreakScreenPortraitContent(
                maxHeight = maxHeight,
                scale = scale,
                progress = progress,
                remainingSeconds = remainingSeconds,
                strictMode = strictMode,
                snoozeMinutes = snoozeMinutes,
                kind = kind,
                suggestionTitle = suggestionTitle,
                suggestionText = suggestionText,
                showSuggestion = showSuggestion,
                isHoldingToSkip = isHoldingToSkip,
                onHoldingChanged = { isHoldingToSkip = it },
                onSkip = onSkip,
                onSnooze = onSnooze
            )
        }
    }
}
