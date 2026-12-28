package `in`.rahulja.vision202020.ui.breakui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.TimeFormatter
import `in`.rahulja.vision202020.ui.spokenTimeRemaining
import `in`.rahulja.vision202020.ui.theme.AlertRed
import `in`.rahulja.vision202020.ui.theme.BreakMutedText
import `in`.rahulja.vision202020.ui.theme.SkyBluePrimary
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun BreakScreenLandscapeContent(
    maxHeight: Dp,
    scale: Float,
    progress: Float,
    remainingSeconds: Int,
    strictMode: Boolean,
    snoozeMinutes: Int,
    kind: BreakKind,
    suggestionTitle: String?,
    suggestionText: String?,
    showSuggestion: Boolean,
    isHoldingToSkip: Boolean,
    onHoldingChanged: (Boolean) -> Unit,
    onSkip: () -> Unit,
    onSnooze: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .defaultMinSize(minHeight = maxHeight)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1.1f)
                .padding(end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Visibility,
                    contentDescription = null,
                    tint = SkyBluePrimary,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(if (kind.isLong) R.string.break_long_title else R.string.break_rest_eyes),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            BreakGuidanceText(
                kind = kind,
                suggestionTitle = suggestionTitle,
                suggestionText = suggestionText,
                showSuggestion = showSuggestion,
                bodyFontSize = 13.sp,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(18.dp))

            BreakActionButtons(
                strictMode = strictMode,
                snoozeMinutes = snoozeMinutes,
                isHoldingToSkip = isHoldingToSkip,
                onHoldingChanged = onHoldingChanged,
                onSkip = onSkip,
                onSnooze = onSnooze
            )
        }

        Column(
            modifier = Modifier
                .weight(0.9f)
                .padding(start = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BreakCountdownCircle(
                scale = scale,
                progress = progress,
                remainingSeconds = remainingSeconds,
                kind = kind,
                size = 160.dp,
                haloSize = 140.dp,
                indicatorSize = 135.dp,
                numberTextSize = if (kind.isLong) 32.sp else 38.sp
            )
        }
    }
}

@Composable
internal fun BreakScreenPortraitContent(
    maxHeight: Dp,
    scale: Float,
    progress: Float,
    remainingSeconds: Int,
    strictMode: Boolean,
    snoozeMinutes: Int,
    kind: BreakKind,
    suggestionTitle: String?,
    suggestionText: String?,
    showSuggestion: Boolean,
    isHoldingToSkip: Boolean,
    onHoldingChanged: (Boolean) -> Unit,
    onSkip: () -> Unit,
    onSnooze: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .defaultMinSize(minHeight = maxHeight)
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Visibility,
            contentDescription = null,
            tint = SkyBluePrimary,
            modifier = Modifier.size(48.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(if (kind.isLong) R.string.break_long_title else R.string.break_rest_eyes),
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        Spacer(modifier = Modifier.height(8.dp))

        BreakGuidanceText(
            kind = kind,
            suggestionTitle = suggestionTitle,
            suggestionText = suggestionText,
            showSuggestion = showSuggestion,
            bodyFontSize = 16.sp,
            lineHeight = 22.sp
        )

        Spacer(modifier = Modifier.height(if (kind.isLong) 24.dp else 36.dp))

        BreakCountdownCircle(
            scale = scale,
            progress = progress,
            remainingSeconds = remainingSeconds,
            kind = kind,
            size = 220.dp,
            haloSize = 190.dp,
            indicatorSize = 180.dp,
            numberTextSize = if (kind.isLong) 44.sp else 52.sp
        )

        Spacer(modifier = Modifier.height(if (kind.isLong) 24.dp else 40.dp))

        BreakActionButtons(
            strictMode = strictMode,
            snoozeMinutes = snoozeMinutes,
            isHoldingToSkip = isHoldingToSkip,
            onHoldingChanged = onHoldingChanged,
            onSkip = onSkip,
            onSnooze = onSnooze
        )
    }
}

@Composable
internal fun BreakGuidanceText(
    kind: BreakKind,
    suggestionTitle: String?,
    suggestionText: String?,
    showSuggestion: Boolean,
    bodyFontSize: TextUnit,
    lineHeight: TextUnit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (!kind.isLong) {
            Text(
                text = stringResource(R.string.break_guidance),
                fontSize = bodyFontSize,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center,
                lineHeight = lineHeight
            )
            if (showSuggestion && !suggestionText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = suggestionText,
                    fontSize = bodyFontSize,
                    color = Color(0xFFCBD5E1),
                    textAlign = TextAlign.Center,
                    lineHeight = lineHeight
                )
            }
        } else if (showSuggestion && !suggestionTitle.isNullOrBlank() && !suggestionText.isNullOrBlank()) {
            Text(
                text = suggestionTitle,
                fontSize = (bodyFontSize.value + 2).sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = suggestionText,
                fontSize = bodyFontSize,
                color = Color(0xFFCBD5E1),
                textAlign = TextAlign.Center,
                lineHeight = lineHeight
            )
        } else {
            Text(
                text = stringResource(R.string.break_long_fallback),
                fontSize = bodyFontSize,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center,
                lineHeight = lineHeight
            )
        }
    }
}

@Composable
internal fun BreakCountdownCircle(
    scale: Float,
    progress: Float,
    remainingSeconds: Int,
    kind: BreakKind,
    size: Dp,
    haloSize: Dp,
    indicatorSize: Dp,
    numberTextSize: TextUnit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size)
    ) {
        Box(
            modifier = Modifier
                .size(haloSize)
                .scale(scale)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            SkyBluePrimary.copy(alpha = 0.25f),
                            Color.Transparent
                        )
                    ),
                    shape = CircleShape
                )
        )

        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(indicatorSize),
            color = SkyBluePrimary,
            trackColor = Color(0xFF334155),
            strokeWidth = 8.dp
        )

        val announcedSeconds = (remainingSeconds.coerceAtLeast(0) + 4) / 5 * 5
        val spokenDescription = spokenTimeRemaining(announcedSeconds)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = spokenDescription
                liveRegion = LiveRegionMode.Polite
            }
        ) {
            Text(
                text = if (kind.isLong) TimeFormatter.format(remainingSeconds) else "$remainingSeconds",
                fontSize = numberTextSize,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 1
            )
            Text(
                text = stringResource(if (kind.isLong) R.string.break_remaining else R.string.break_seconds),
                fontSize = 14.sp,
                color = BreakMutedText
            )
        }
    }
}

@Composable
internal fun BreakActionButtons(
    strictMode: Boolean,
    snoozeMinutes: Int,
    isHoldingToSkip: Boolean,
    onHoldingChanged: (Boolean) -> Unit,
    onSkip: () -> Unit,
    onSnooze: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnSkip by rememberUpdatedState(onSkip)
    val currentOnHoldingChanged by rememberUpdatedState(onHoldingChanged)
    val holdSkipLabel = stringResource(R.string.break_hold_skip)
    val holdProgressLabel = stringResource(R.string.break_hold_progress)
    val skipActionLabel = stringResource(R.string.break_skip_action)
    val requiresHold = BreakActionPolicy.requiresHoldToSkip(strictMode)
    val holdProgress by animateFloatAsState(
        targetValue = if (isHoldingToSkip) 1f else 0f,
        animationSpec = tween(durationMillis = if (isHoldingToSkip) HOLD_TO_SKIP_MS.toInt() else 0),
        label = "holdToSkipProgress"
    )
    var confirmingSkip by remember { mutableStateOf(false) }
    var pendingSkip by remember { mutableStateOf(false) }

    // Defer skip until after pointer handler completes to avoid double-resume
    // of Compose's pointerAwaiter (upstream bug: not nulled after timeout resume)
    LaunchedEffect(pendingSkip) {
        if (pendingSkip) {
            pendingSkip = false
            currentOnSkip()
        }
    }

    if (confirmingSkip) {
        // Inline instead of a Dialog: the overlay window has no activity token for a dialog window.
        SkipConfirmation(
            onConfirm = {
                confirmingSkip = false
                currentOnSkip()
            },
            onCancel = { confirmingSkip = false },
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (requiresHold) {
            // Kept above the button so the user's thumb cannot hide the hold feedback.
            Text(
                text = if (isHoldingToSkip) stringResource(R.string.break_keep_holding) else "",
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp,
                modifier = Modifier.height(18.dp)
            )
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .height(6.dp)
                    .background(Color(0xFF334155), RoundedCornerShape(3.dp))
                    .semantics {
                        contentDescription = holdProgressLabel
                        progressBarRangeInfo = ProgressBarRangeInfo(holdProgress, 0f..1f)
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(holdProgress)
                        .height(6.dp)
                        .background(Color(0xFF38BDF8), RoundedCornerShape(3.dp))
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onSnooze,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFCBD5E1)),
                modifier = Modifier.height(48.dp)
            ) {
                Text(
                    text = stringResource(R.string.break_snooze, snoozeMinutes),
                    fontSize = 14.sp
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            if (requiresHold) {
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                            contentDescription = holdSkipLabel
                            // A two-second hold is not possible with TalkBack; the click action opens
                            // the confirmation (the custom action below stays as a redundant path).
                            onClick {
                                confirmingSkip = true
                                true
                            }
                            customActions = listOf(
                                CustomAccessibilityAction(skipActionLabel) {
                                    confirmingSkip = true
                                    true
                                }
                            )
                        }
                        .background(
                            color = if (isHoldingToSkip) AlertRed else Color(0xFF334155),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown()
                                currentOnHoldingChanged(true)
                                val released = withTimeoutOrNull(HOLD_TO_SKIP_MS) {
                                    waitForUpOrCancellation()
                                    true
                                }
                                currentOnHoldingChanged(false)
                                // Timeout expired while still pressed: a real 2s hold.
                                if (released == null) pendingSkip = true
                            }
                        }
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = holdSkipLabel,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                Button(
                    onClick = onSkip,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.break_skip),
                        fontSize = 14.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
internal fun SkipConfirmation(onConfirm: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val confirmTitle = stringResource(R.string.break_skip_confirm_title)
    val focusRequester = remember { FocusRequester() }

    // Move accessibility focus to the confirmation pane when it appears; focus supersedes a
    // manual TYPE_ANNOUNCEMENT (which would double-speak the title).
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(
        modifier = modifier
            .focusRequester(focusRequester)
            .focusable()
            .semantics { paneTitle = confirmTitle },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.break_skip_confirm_title),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.break_skip_confirm_message),
            fontSize = 14.sp,
            color = Color(0xFF94A3B8),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFCBD5E1)),
                modifier = Modifier.height(48.dp)
            ) {
                Text(text = stringResource(R.string.break_skip_confirm_cancel), fontSize = 14.sp)
            }
            Spacer(modifier = Modifier.width(16.dp))
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                modifier = Modifier.height(48.dp)
            ) {
                Text(text = stringResource(R.string.break_skip_confirm_action), fontSize = 14.sp, color = Color.White)
            }
        }
    }
}
