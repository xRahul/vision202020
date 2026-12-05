# Vision 20-20-20 UX/Accessibility Review

**Against:** Material Design 3 (m3.material.io) + WCAG 2.1 AA (w3.org/WAI/WCAG21/quickref/)

**Review Date:** 2026-12-04

---

## Executive Summary

| Area | Verdict | Priority |
|------|---------|----------|
| Color System | CONCERN | P0 |
| Typography | CONCERN | P1 |
| Touch Targets | CONCERN | P1 |
| Semantics & Screen Reader | CONCERN | P1 |
| Focus & Navigation | FAIL | P0 |
| Motion | FAIL | P0 |
| RTL | CONCERN | P2 |
| Theme Switching | CONCERN | P1 |
| Widget/Tile Accessibility | CONCERN | P1 |
| Notification Accessibility | CONCERN | P1 |
| Error/Empty States | CONCERN | P2 |

---

## 1. Color System

**Files:** `ui/theme/Color.kt`, `ui/theme/Theme.kt`

### Verdict: CONCERN
**WCAG Criterion:** 1.4.3 Contrast (Minimum) — 4.5:1 normal, 3:1 large/UI

### Gaps

| Issue | Details | Contrast Ratio |
|-------|---------|----------------|
| OLED Black surface vs onSurface | `#000000` / `#FFFFFF` = 21:1 ✓ | PASS |
| OLED surfaceVariant vs onSurfaceVariant | `#121212` / `#A1A1AA` = 7.3:1 ✓ | PASS |
| OLED Outline | `#27272A` on `#000000` = 4.9:1 ✓ | PASS |
| Dark Slate surfaceVariant vs onSurfaceVariant | `#334155` / `#94A3B8` = 5.2:1 ✓ | PASS |
| Light surfaceVariant vs onSurfaceVariant | `#F1F5F9` / `#475569` = 3.8:1 ✗ | **FAIL** (needs 4.5:1) |
| SkyBluePrimary on Light onPrimary | `#38BDF8` on `#FFFFFF` = 1.8:1 ✗ | **FAIL** (needs 4.5:1) |
| SkyBluePrimary on Dark onPrimary | `#38BDF8` on `#0F172A` = 8.1:1 ✓ | PASS |
| AlertRed on white | `#EF4444` on `#FFFFFF` = 4.5:1 ✓ | PASS (barely) |

**Missing Dynamic Color (Material You):** No `dynamicColorScheme()` integration. The app uses static color schemes only.

**System Theme Option:** `AppThemeMode` has `LIGHT`, `DARK`, `OLED_BLACK` — **no `SYSTEM` option** that follows device theme.

### Fixes

```kotlin
// Color.kt - Fix Light surfaceVariant contrast
val LightOnSurfaceVariant = Color(0xFF334155)  // Was #475569
val LightOutline = Color(0xFF94A3B8)           // Was #CBD5E1

// Theme.kt - Add System theme mode + Dynamic Color
enum class AppThemeMode {
    LIGHT, DARK, OLED_BLACK, SYSTEM  // Add SYSTEM
}

@Composable
fun VisionTheme(appTheme: AppThemeMode = AppThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val colorScheme = when (appTheme) {
        AppThemeMode.LIGHT -> LightColorScheme
        AppThemeMode.DARK -> DarkColorScheme
        AppThemeMode.OLED_BLACK -> OledColorScheme
        AppThemeMode.SYSTEM -> {
            val isDark = LocalConfiguration.current.uiMode.and(Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES
            if (isDark) DarkColorScheme else LightColorScheme
        }
    }
    // For Dynamic Color (API 31+):
    // val dynamicScheme = rememberDynamicColorScheme()
    // MaterialTheme(colorScheme = dynamicScheme ?: colorScheme, content = content)
    MaterialTheme(colorScheme = colorScheme, content = content)
}
```

### Priority: **P0** (Light theme contrast failures block WCAG AA)

---

## 2. Typography

**Files:** `ui/text/TimerStatusText.kt`, `ui/main/MainScreen.kt`, `ui/breakui/BreakScreenContent.kt`

### Verdict: CONCERN
**WCAG Criterion:** 1.4.4 Resize Text (AA), 1.4.12 Text Spacing (AA)

### Gaps

| Issue | Details |
|-------|---------|
| No Material 3 Type Scale | Uses hardcoded `sp` values (18.sp, 14.sp, 13.sp, 12.sp) instead of `MaterialTheme.typography.displayLarge`, `headlineMedium`, `bodyLarge`, `labelLarge` |
| Timer autoSize | Uses `TextAutoSize.StepBased` — good, but no `fontVariationSettings` for variable fonts |
| Letter spacing | Not set anywhere — Material 3 recommends `-0.5px` for display, `0.15px` for body |
| Line height | Only set in `PermissionGateCard` (18.sp) — inconsistent |
| Font weights | Uses `FontWeight.ExtraBold`, `Bold`, `SemiBold`, `Medium` — should map to M3 scale (400/500/600/700) |
| Scalable text | No `fontScale` handling — large text may clip in fixed-height containers (e.g., 50.dp buttons) |

### Fixes

```kotlin
// TimerStatusText.kt - Use M3 typography
@Composable
fun TimerDisplay(remainingSeconds: Int) {
    val style = MaterialTheme.typography.displayLarge.copy(
        fontWeight = FontWeight.W700,
        letterSpacing = (-0.5).sp,
        lineHeight = 64.sp
    )
    Text(
        text = NotificationHelper.formatTime(remainingSeconds),
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

// BreakScreenContent.kt - Use M3 typography for guidance
Text(
    text = stringResource(R.string.break_guidance),
    style = MaterialTheme.typography.bodyLarge.copy(
        letterSpacing = 0.15.sp,
        lineHeight = 24.sp
    )
)

// SettingsScreen.kt - Apply to all text
Text(
    text = title,
    style = MaterialTheme.typography.titleLarge  // Was 16.sp + Bold
)
```

### Priority: **P1** (Scalable text & M3 consistency)

---

## 3. Touch Targets

**Files:** `ui/main/MainScreen.kt`, `ui/breakui/BreakScreenContent.kt`, `ui/settings/SettingsScreen.kt`, `ui/components/PermissionGateCard.kt`

### Verdict: CONCERN
**WCAG Criterion:** 2.5.5 Target Size (AAA) — 44×44 CSS px minimum; 48×48 dp recommended

### Gaps

| Component | Current Size | Required | Status |
|-----------|-------------|----------|--------|
| MainScreen: CircularProgressIndicator | `indicatorSize` (dynamic) | 48dp | ? |
| MainScreen: OutlinedButton (Take Break) | `height(50.dp)` ✓ | 48dp | PASS |
| MainScreen: IconButton (Reset/Stop) | `size(50.dp)` ✓ | 48dp | PASS |
| MainScreen: Stop Button (break active) | `height(50.dp)` ✓ | 48dp | PASS |
| BreakScreenContent: OutlinedButton (Snooze) | `height(48.dp)` ✓ | 48dp | PASS |
| BreakScreenContent: Skip Confirmation buttons | `height(48.dp)` ✓ | 48dp | PASS |
| BreakScreenContent: Hold-to-skip area | Touch slop only | 48dp × 48dp | **FAIL** — no visual target |
| SettingsScreen: Switch | Default (material) | 48dp | PASS |
| SettingsScreen: FilterChip (Theme) | Default | 48dp | PASS |
| SettingsScreen: OutlinedButton (Battery) | Default | 48dp | PASS |
| PermissionGateCard: Button | Default | 48dp | PASS |
| Widget: Button | Glance default | 48dp | ? (Glance handles) |
| Tile: Tap target | Full tile | N/A | PASS |

**Critical:** Hold-to-skip in `BreakActionButtons` has **no visible 48dp touch target** — user must hold anywhere on the skip button for 2s, but the button itself is only `OutlinedButton` height 48dp. The "hold" affordance is invisible.

**Spacing:** 16dp between action buttons (MainScreen: 16.dp, BreakScreen: 16.dp) — meets 8dp minimum.

### Fixes

```kotlin
// BreakScreenContent.kt - Make hold-to-skip target explicit
@Composable
private fun SkipButton(
    strictMode: Boolean,
    isHoldingToSkip: Boolean,
    onHoldingChanged: (Boolean) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val holdProgress = remember { mutableStateOf(0f) }
    // Explicit 48x48 minimum target with visual ring
    Box(
        modifier = modifier
            .size(56.dp)  // 48dp + 8dp padding
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isHoldingToSkip) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .combinedClickable(
                onClick = { /* no single-tap action in strict */ },
                onLongClick = { /* not used */ },
                onClickLabel = stringResource(R.string.break_skip_action),
                onLongClickLabel = stringResource(R.string.break_hold_skip)
            ) {
                // Custom hold detection with visual feedback
                PointerInput(Unit) {
                    detectTapGestures(
                        onPress = { holdProgress.value = 1f; onHoldingChanged(true) },
                        onPressUp = { holdProgress.value = 0f; onHoldingChanged(false) },
                        onLongPress = { onSkip() }
                    )
                }
            }
    ) {
        // Circular progress ring during hold
        if (holdProgress.value > 0) {
            CircularProgressIndicator(
                progress = holdProgress.value,
                modifier = Modifier.size(48.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 4.dp
            )
        }
        Icon(
            imageVector = Icons.Default.SkipNext,
            contentDescription = stringResource(R.string.break_skip_action),
            tint = MaterialTheme.colorScheme.onSurface
        )
    }
}
```

### Priority: **P1** (Hold-to-skip invisible target)

---

## 4. Semantics & Screen Reader

**Files:** All composables

### Verdict: CONCERN
**WCAG Criterion:** 1.3.1 Info & Relationships, 4.1.2 Name/Role/Value, 2.2.2 Pause/Stop/Hide, 4.1.3 Status Messages

### Gaps

| Component | Missing Semantics | Impact |
|-----------|-------------------|--------|
| MainScreen: Circular timer | No `stateDescription` for progress | TalkBack can't announce "45% complete" |
| MainScreen: Timer text | No `liveRegion = Polite` for countdown | Time updates not announced |
| MainScreen: Buttons | `contentDescription` present ✓ | PASS |
| BreakScreenContent: Timer | No `liveRegion` for countdown | Break time not announced |
| BreakScreenContent: Skip confirmation | `paneTitle` on Column ✓ | PASS |
| BreakScreenContent: Hold-to-skip | No `stateDescription` for hold progress | User doesn't know hold progress |
| SettingsScreen: Switch | `contentDescription` missing (uses label) | Label acts as name — acceptable |
| SettingsScreen: Theme chips | `contentDescription` missing | Chip state not announced |
| PermissionGateCard: Icon | `contentDescription = null` ✓ (decorative) | PASS |
| PermissionGateCard: Button | Text as label ✓ | PASS |
| Widget: Text | Glance `Text` — no semantics API | **FAIL** — Glance has no TalkBack support |
| Widget: Button | Glance `Button` — no `contentDescription` | **FAIL** |
| Tile: `stateDescription` | Set on API 30+ ✓ | PASS |
| Notification: Chronometer | `setUsesChronometer(true)` + `setChronometerCountDown(true)` ✓ | PASS |
| Notification: Actions | Labels present ✓ | PASS |

**Critical:** Widget (Glance) has **zero TalkBack support** — `androidx.glance` does not expose semantics. Tile has `stateDescription` only on API 30+.

### Fixes

```kotlin
// MainScreen.kt - Add live region for timer
val spokenTime = spokenTimeRemaining(status.remainingSeconds)
Box(
    modifier = Modifier
        .size(outerSize)
        .semantics(mergeDescendants = true) {
            contentDescription = spokenDescription
            // Announce time changes politely
            liveRegion = LiveRegionMode.Polite
            // Explicit progress for circular indicator
            stateDescription = "${(progress * 100).toInt()}% complete"
        }
) { ... }

// BreakScreenContent.kt - Live region for break timer
Column(
    modifier = Modifier
        .fillMaxSize()
        .semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = "Eye rest break: $remainingSeconds seconds remaining"
        }
) { ... }

// SettingsScreen.kt - Chips need selection state
FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label) },
    modifier = Modifier.semantics { selected = selected }  // Announce selected
)

// Widget - Cannot fix in Glance; document limitation
// Consider: add app shortcut instead for a11y
```

### Priority: **P1** (Live regions critical for timer UX)

---

## 5. Focus & Navigation

**Files:** All screens

### Verdict: FAIL
**WCAG Criterion:** 2.4.3 Focus Order, 2.4.7 Focus Visible, 2.1.1 Keyboard, 2.1.2 No Keyboard Trap

### Gaps

| Issue | Details |
|-------|---------|
| No `focusRequester` anywhere | Cannot programmatically move focus (e.g., on overlay show, dialog open) |
| No `FocusTraversal` order | Default order may not match visual order |
| Overlay (BreakScreenContent) | **No focus trap** — Tab/DPad can escape to background app |
| SettingsScreen: BackHandler | Swallows back but no focus restore to trigger button |
| MainScreen: Settings dialog | Opens inline (not Dialog) — no focus trap needed |
| Skip links | None — no "Skip to main content" for keyboard users |
| Focus indicators | Relies on Material defaults — may be invisible on OLED black |

**Critical:** Break overlay (`OverlayManager`) shows full-screen ComposeView with `FLAG_NOT_TOUCH_MODAL` — **keyboard focus escapes to underlying app**. No `FocusRequester` to trap focus inside break screen.

### Fixes

```kotlin
// BreakScreenContent.kt - Trap focus in overlay
@Composable
fun BreakScreenContent(...) {
    val focusRequester = remember { FocusRequester() }
    val focusOwner = LocalFocusManager.current
    
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()  // Trap on show
    }
    
    // Prevent focus escape
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onFocusEvent { focusOwner.moveFocus(FocusDirection.Down) }  // Loop
            .focusRequester(focusRequester)
            .focusProperties { canFocus = true }
    ) {
        // ... content
    }
}

// OverlayManager.kt - Ensure focusable window
val layoutParams = WindowManager.LayoutParams(...).apply {
    // Add focusable flags
    flags = flags or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
    // On API 26+: FLAG_NOT_FOCUSABLE must be FALSE for overlay to receive focus
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    }
}

// MainScreen.kt - Focus order for primary actions
Column {
    // Timer (not focusable)
    Row(Modifier.focusTarget()) {  // Group buttons
        OutlinedButton(...)  // Take Break - first
        IconButton(...)      // Reset - second
        IconButton(...)      // Stop - third
    }
}

// SettingsScreen.kt - Restore focus on back
val settingsTriggerRef = remember { FocusRequester() }
SettingsScreen(onBack = {
    isSettingsOpen = false
    settingsTriggerRef.requestFocus()  // Return to settings button
})
```

### Priority: **P0** (Overlay focus trap blocks keyboard/DPad users)

---

## 6. Motion

**Files:** All animations

### Verdict: FAIL
**WCAG Criterion:** 2.3.3 Animation from Interactions (AAA) — prefers-reduced-motion

### Gaps

| Issue | Details |
|-------|---------|
| No `prefers-reduced-motion` check | `LocalConfiguration.current` not queried for `uiMode` |
| CircularProgressIndicator | Uses indeterminate/auto animation — no disable |
| Hold-to-skip progress ring | Custom animation — no reduced-motion respect |
| Screen transitions | `enableEdgeToEdge()` but no shared element transitions |
| Compose `animate* APIs` | Not used — all animations implicit (progress indicator, crossfade) |
| Spring/damping | Not specified — defaults may feel stiff |

**Critical:** App **completely ignores** "Remove animations" (Developer Options) / "Reduce motion" (Accessibility). Timer progress animation runs continuously.

### Fixes

```kotlin
// Theme.kt or CompositionLocal - Reduced motion flag
val LocalReducedMotion = compositionLocalOf { false }

@Composable
fun VisionTheme(..., content: @Composable () -> Unit) {
    val reducedMotion = LocalConfiguration.current
        .let { (it.uiMode and Configuration.UI_MODE_NIGHT_MASK) } // Wrong - use:
        // Actually: settings Global -> Settings.Secure.TRANSITION_ANIMATION_SCALE == 0
        // Or: AccessibilityManager.isReduceMotionEnabled()
    val context = LocalContext.current
    val a11yManager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val reduceMotion = a11yManager.isReduceMotionEnabled
    
    CompositionLocalProvider(LocalReducedMotion provides reduceMotion) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

// BreakScreenContent.kt - Respect reduced motion
@Composable
fun HoldProgressRing(progress: Float, modifier: Modifier = Modifier) {
    val reduceMotion = LocalReducedMotion.current
    if (reduceMotion) {
        // Static ring at final state
        CircularProgressIndicator(
            progress = progress.coerceIn(0f, 1f),
            modifier = modifier,
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 4.dp
        )
    } else {
        // Animated
        val animatedProgress = animateFloatAsState(
            targetValue = progress,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumStiff)
        )
        CircularProgressIndicator(
            progress = animatedProgress.value,
            modifier = modifier,
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 4.dp
        )
    }
}

// Circular timer - Disable indeterminate animation if reduced
CircularProgressIndicator(
    progress = { if (reduceMotion) progress else progress }, // indeterminate anim runs internally
    // No direct API to disable; consider custom implementation
)
```

### Priority: **P0** (Violates WCAG 2.3.3 AAA; users with vestibular disorders affected)

---

## 7. RTL

**Files:** All layouts

### Verdict: CONCERN
**WCAG Criterion:** 1.3.2 Meaningful Sequence, 3.1.2 Language of Parts

### Gaps

| Issue | Details |
|-------|---------|
| `Arrangement.Center` / `Alignment.CenterHorizontally` | Symmetric — RTL safe |
| `Modifier.padding(16.dp)` | Symmetric — RTL safe |
| `Row(horizontalArrangement = Arrangement.Center)` | Center — RTL safe |
| `Spacer(Modifier.width(16.dp))` | **Hardcoded LTR spacing** — should use `padding(start/end)` |
| `Icon` directionality | `Icons.Default.Refresh`, `Stop`, `SkipNext` — symmetric ✓ |
| `IconButton` with `Refresh` | Rotation direction may need RTL mirror |
| Text alignment | `TextAlign.Center` / `TextAlign.Start` — `Start` is RTL-aware ✓ |
| `LayoutDirection` | Not explicitly tested — Compose defaults to RTL from system |

**Specific Issues:**
- `BreakActionButtons`: `Spacer(Modifier.width(16.dp))` between Snooze and Skip — should be `Modifier.padding(start = 16.dp)` on second button
- `MainScreen`: `Row` with 3 buttons — order reverses in RTL (Stop, Reset, Take Break) which may be wrong UX
- `PermissionGateCard`: `Row` with Icon + Spacer + Text — icon should be at `start`

### Fixes

```kotlin
// BreakActionButtons.kt - RTL-safe spacing
Row(
    horizontalArrangement = Arrangement.spacedBy(16.dp),  // Auto RTL
    verticalAlignment = Alignment.CenterVertically
) {
    OutlinedButton(...) { Text(...) }  // Snooze
    OutlinedButton(...) { Text(...) }  // Skip/Hold
}

// PermissionGateCard.kt - RTL-safe icon placement
Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(..., modifier = Modifier.padding(end = 12.dp))  // end = RTL-aware
    Text(...)
}

// MainScreen.kt - Force LTR for action order if needed
// OR: Use Arrangement.spacedBy and accept RTL reversal (Material standard)
Row(
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    modifier = Modifier.fillMaxWidth()
) {
    // In RTL: Stop | Reset | Take Break (reversed)
    // Consider: wrap in CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr)
}
```

### Priority: **P2** (Test on RTL device; most layouts auto-mirror)

---

## 8. Theme Switching

**Files:** `ui/theme/Theme.kt`, `ui/settings/SettingsScreen.kt`, `data/TimerPreferences.kt`, `data/PreferencesRepository.kt`

### Verdict: CONCERN
**WCAG Criterion:** 1.4.8 Visual Presentation (AAA) — user choice of colors

### Gaps

| Feature | Status |
|---------|--------|
| OLED Black / Dark / Light | ✓ Implemented |
| System theme | ✗ **Missing** (no `SYSTEM` enum value) |
| Immediate apply | ✓ `VisionTheme(appTheme = preferences.appTheme)` in `MainActivity` & `BreakActivity` |
| Persistence | ✓ DataStore `APP_THEME` key |
| Widget sync | ✗ **Partial** — `VisionGlanceColorProviders` only has `light`/`dark`, **no OLED** |
| Overlay sync | ✓ `OverlayManager.appThemeState` passed to `BreakScreenContent` |
| Tile sync | N/A (Tile uses system colors) |
| Notification sync | N/A (System colors) |

**Critical:** Widget (`VisionGlanceWidget`) uses `VisionGlanceColorProviders` with only `light`/`dark` schemes. **OLED Black not supported in widget** — widget shows Dark Slate colors even when app is OLED.

### Fixes

```kotlin
// TimerPreferences.kt - Add SYSTEM
enum class AppThemeMode {
    LIGHT, DARK, OLED_BLACK, SYSTEM
}

// Theme.kt - Resolve SYSTEM
@Composable
fun VisionTheme(appTheme: AppThemeMode = AppThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val resolvedTheme = when (appTheme) {
        AppThemeMode.SYSTEM -> {
            val isDark = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES
            if (isDark) AppThemeMode.DARK else AppThemeMode.LIGHT
        }
        else -> appTheme
    }
    // ... use resolvedTheme for colorScheme selection
}

// VisionGlanceWidget.kt - Add OLED to Glance
val VisionGlanceColorProviders = ColorProviders(
    light = LightColorScheme,
    dark = DarkColorScheme,
    // Glance doesn't support 3rd scheme; map OLED -> dark for widget
)

// SettingsScreen.kt - Add SYSTEM option
private fun ThemeChip(...) { ... }
// Add 4th chip for "System"
FilterChip(
    selected = appTheme == AppThemeMode.SYSTEM,
    onClick = { onAppThemeChanged(AppThemeMode.SYSTEM) },
    label = { Text(stringResource(R.string.theme_system)) }  // Add string
)
```

### Priority: **P1** (Widget OLED mismatch visible to users)

---

## 9. Widget/Tile Accessibility

**Files:** `widget/VisionGlanceWidget.kt`, `tile/VisionTileService.kt`

### Verdict: CONCERN
**WCAG Criterion:** 1.4.3 Contrast, 2.5.5 Target Size, 4.1.2 Name/Role/Value

### Gaps

| Component | Issue | Severity |
|-----------|-------|----------|
| Widget: Text contrast | Uses `GlanceTheme.colors.onSurface` / `onSurfaceVariant` — depends on `VisionGlanceColorProviders` (no OLED) | Medium |
| Widget: Button | No `contentDescription` — Glance `Button` has no semantics API | **High** |
| Widget: Touch target | Glance `Button` default size — may be < 48dp on small widget | Medium |
| Widget: Focus | Glance widgets not focusable via DPad | Medium |
| Tile: `stateDescription` | Only API 30+ ✓ | Low |
| Tile: Label | `android:label="@string/tile_name"` ✓ | PASS |
| Tile: Icon | Monochrome vector ✓ | PASS |

**Critical:** Glance **has no accessibility semantics support** (as of 2024). Widget is invisible to TalkBack.

### Fixes

```kotlin
// VisionGlanceWidget.kt - Best effort for Glance
Button(
    text = TimerStatusText.actionLabel(context, status, strictMode),
    onClick = buttonAction,
    // No contentDescription param in Glance Button
    // Workaround: Make text descriptive enough
)

// Add explicit size for touch target
Button(
    text = "...",
    onClick = buttonAction,
    modifier = GlanceModifier.size(120.dp, 48.dp)  // Ensure 48dp height
)

// VisionTileService.kt - Already good, ensure subtitle is descriptive
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    tile.stateDescription = "Vision 20-20-20: $subtitle"  // Prepend app name
}
```

**Long-term:** Consider app shortcut instead of widget for a11y.

### Priority: **P1** (Widget invisible to screen readers)

---

## 10. Notification Accessibility

**Files:** `service/NotificationHelper.kt`

### Verdict: CONCERN
**WCAG Criterion:** 1.3.1 Info & Relationships, 4.1.3 Status Messages, 2.2.2 Pause/Stop/Hide

### Gaps

| Feature | Status |
|---------|--------|
| Chronometer | `setUsesChronometer(true)` + `setChronometerCountDown(true)` ✓ |
| Action labels | Clear: "Pause", "Rest Now", "Snooze 5m", "Stop" ✓ |
| Progress bar | `setProgress()` for timer ✓ |
| Channel importance | Timer: LOW, Break: HIGH ✓ |
| Sound/Vibration | Controlled by preferences ✓ |
| Full-screen intent | Break alert uses `setFullScreenIntent` ✓ |
| Text clarity | "Look 20 feet away: 12s left" — clear ✓ |
| Ongoing vs dismissible | Timer: ongoing, Break: auto-cancel ✓ |

**Issues:**
- No `setContentDescription` for TalkBack — relies on `contentText`
- Timer channel `IMPORTANCE_LOW` — may not announce on some devices
- No `setGroup` for stacking — multiple notifications possible?
- Chronometer announces raw numbers — not "12 seconds remaining"

### Fixes

```kotlin
// NotificationHelper.kt - Add content descriptions
fun buildTimerNotification(...): Notification {
    val builder = NotificationCompat.Builder(...)
        // ... existing
        .setContentDescription(spokenTimeRemaining(status.remainingSeconds))  // API 34+
        .setStyle(
            NotificationCompat.BigTextStyle()
                .bigText(contentText)
                .setBigContentTitle(title)
        )
    
    // For API < 34, use extras
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        builder.extras.putCharSequence(
            NotificationCompat.EXTRA_CONTENT_DESCRIPTION,
            spokenTimeRemaining(status.remainingSeconds)
        )
    }
}

// Break alert - Ensure TalkBack reads chronometer correctly
fun buildBreakAlertNotification(...): Notification {
    // ... existing
    // Add spoken time to content text for pre-API 34
    .setContentText(
        context.getString(R.string.notif_content_break, formatTime(remainingSeconds)) +
        ". " + spokenTimeRemaining(remainingSeconds)
    )
}

// Channel - Consider DEFAULT for timer to ensure announcements
val timerChannel = NotificationChannel(
    CHANNEL_ID_TIMER,
    context.getString(R.string.channel_timer_name),
    NotificationManager.IMPORTANCE_DEFAULT  // Was LOW
).apply { ... }
```

### Priority: **P1** (Chronometer + content description for TalkBack)

---

## 11. Error/Empty States

**Files:** `ui/main/MainScreen.kt`, `ui/components/PermissionGateCard.kt`, `overlay/OverlayManager.kt`, `ui/breakui/BreakActivity.kt`

### Verdict: CONCERN
**WCAG Criterion:** 3.3.1 Error Identification, 3.3.3 Error Suggestion, 2.5.5 Target Size

### Gaps

| Scenario | Current UX | Gap |
|----------|------------|-----|
| Overlay permission denied | `PermissionGateCard` shows "Grant Overlay Access" button → opens settings | No inline explanation of *why* needed; button label generic |
| Overlay unavailable (OEM) | `OverlayManager.showBreakOverlay()` catches exception, logs, returns silently | **No user feedback** — break simply doesn't appear |
| Notification permission denied | `PermissionGateCard` + rationale flow | Good — opens app settings if denied twice |
| Full-screen intent denied | `PermissionGateCard` → opens settings | Good |
| Break channel disabled | `PermissionGateCard` with Warning icon | Good |
| Battery optimization not exempted | `PermissionGateCard` | Good |
| No session restore (cold start) | `BreakActivity` waits 2s, finishes if no break | **Silent dismiss** — user sees flash then nothing |
| Strict mode + skip attempt | Hold-to-skip UI appears | Good — but no explanation of *why* hold needed |
| Network error (none) | App works offline | N/A |

**Critical:** `OverlayManager` **swallows overlay failures silently** — if `canDrawOverlays()` returns false or `addView()` throws, the break simply doesn't show. No fallback notification, no toast, no UI indication.

### Fixes

```kotlin
// OverlayManager.kt - Surface errors to UI
fun showBreakOverlay(...) {
    if (!canDrawOverlays()) {
        // Trigger fallback: show break as full-screen notification instead
        onOverlayUnavailable?.invoke()  // Add callback
        return
    }
    try {
        windowManager.addView(composeView, layoutParams)
    } catch (e: Exception) {
        Log.w("OverlayManager", "Failed to show overlay", e)
        onOverlayUnavailable?.invoke()  // Notify caller
    }
}

// MainActivity.kt - Handle overlay failure
MainScreen(
    ...,
    onTriggerBreak = { 
        VisionTimerService.start(this)  // Ensure service running
        // OverlayManager will call back if failed
    }
)

// BreakActivity.kt - Better cold start UX
LaunchedEffect(Unit) {
    kotlinx.coroutines.delay(2000)
    if (!sawBreak) {
        // Show brief message before finishing
        Toast.makeText(this, "No active break session", Toast.LENGTH_SHORT).show()
        finish()
    }
}

// PermissionGateCard.kt - Improve overlay rationale
if (showOverlayCard && !hasOverlayPermission) {
    PermissionCard(
        ...
        body = stringResource(R.string.permission_overlay_body_detailed)  // Add detail
        buttonLabel = stringResource(R.string.permission_grant_overlay)
        onClick = { ... }
    )
}
```

Add string:
```xml
<string name="permission_overlay_body_detailed">
The 20-second eye rest screen must appear over any app — even while reading or watching videos.
Grant "Display over other apps" so Vision 20-20-20 can protect your eyes reliably.
</string>
```

### Priority: **P2** (Silent overlay failure is data loss)

---

## Summary: Top 5 Fixes (Priority Order)

| # | Area | Fix | Effort | Risk |
|---|------|-----|--------|------|
| 1 | Focus | Add focus trap in `BreakScreenContent` + `OverlayManager` focusable flags | Medium | Low |
| 2 | Motion | Add `AccessibilityManager.isReduceMotionEnabled` check + disable animations | Low | Low |
| 3 | Color | Fix Light theme contrasts (`LightOnSurfaceVariant`, `LightOutline`, `SkyBluePrimary` on light) | Low | Low |
| 4 | Semantics | Add `liveRegion=Polite` + `stateDescription` to all timer screens | Low | Low |
| 5 | Theme | Add `SYSTEM` theme mode + widget OLED support | Medium | Medium |

---

## Test Checklist (Manual)

- [ ] Enable "Remove animations" → verify timer progress doesn't animate
- [ ] Enable TalkBack → navigate all screens, verify announcements
- [ ] Switch to RTL (Hebrew/Arabic) → verify layout mirroring
- [ ] Set Light theme → verify contrast with colour contrast analyser
- [ ] Set System theme → verify follows device theme
- [ ] Use DPad/keyboard → verify focus order, trap in overlay
- [ ] Test widget with TalkBack → document limitations
- [ ] Test tile → verify `stateDescription` announced
- [ ] Deny overlay permission → verify fallback notification appears
- [ ] Cold-start break alert → verify graceful "no session" message

---

*Review conducted against Material Design 3 spec (2024) and WCAG 2.1 AA. Compose version: BOM 2024.x. minSdk 26, targetSdk 36.*