# Screen Specs & State Tables

## Screen Inventory

| Screen ID | Screen Name | Type | Entry Points | Exit Points |
|-----------|-------------|------|--------------|-------------|
| S01 | Main Screen | Primary Activity | App launch, Quick Settings tile, Glance widget, Notification tap | Settings (nav), Break overlay (auto), Background (home) |
| S02 | Settings Screen | Secondary Activity | Main screen (gear icon), Deep link | Main screen (back/up) |
| S03 | Break Screen | Full-screen Overlay / Activity | Timer expiry (auto), Main screen (skip break) | Main screen (complete/skip/snooze) |
| S04 | Quick Settings Tile | System Tile | Notification shade (swipe down) | Toggle service, Long press → Main screen |
| S05 | Glance Widget | Home Screen Widget | Home screen (pin) | Tap button → Main screen, Tap elsewhere → Main screen |

---

## State Tables

### S01 — Main Screen

| State | Visual Elements | Text Content | Primary Action | Secondary Action | Accessibility Labels |
|-------|-----------------|--------------|----------------|------------------|----------------------|
| **Idle** | • Large circular progress (0%)<br>• Center: "20:00"<br>• Start button (green, FAB)<br>• Gear icon (top-right) | Title: "Vision 20-20-20"<br>Subtitle: "Ready to protect your eyes"<br>Button: "Start" | Start session → transitions to **Working** | Settings (gear) → opens S02 | Progress: "Work timer, not started"<br>Button: "Start 20 minute work session"<br>Settings: "Open settings" |
| **Working** | • Circular progress (counting down)<br>• Center: MM:SS remaining<br>• Pause button (amber, FAB)<br>• Gear icon (disabled) | Title: "Working"<br>Subtitle: "Next break in {time}"<br>Button: "Pause" | Pause → transitions to **Working (paused)** | None (gear disabled during active session) | Progress: "Work timer, {time} remaining"<br>Button: "Pause work session" |
| **Working (paused)** | • Circular progress (paused, amber ring)<br>• Center: MM:SS remaining<br>• Resume button (green, FAB)<br>• Stop button (ghost, below FAB)<br>• Gear icon (disabled) | Title: "Paused"<br>Subtitle: "Work session paused"<br>Primary: "Resume"<br>Secondary: "Stop" | Resume → transitions to **Working** | Stop → transitions to **Idle** | Progress: "Work timer paused, {time} remaining"<br>Primary: "Resume work session"<br>Secondary: "Stop and reset session" |
| **Break** | • Circular progress (break countdown)<br>• Center: MM:SS remaining<br>• "Look away" illustration<br>• Skip button (ghost)<br>• Snooze button (outlined) | Title: "Break Time"<br>Subtitle: "Look 20 feet away for 20 seconds"<br>Skip: "Skip"<br>Snooze: "Snooze 1m" | Auto-complete → returns to **Working** | Skip → returns to **Working**<br>Snooze → transitions to **Snoozed** | Progress: "Break timer, {time} remaining"<br>Skip: "Skip this break"<br>Snooze: "Delay break by 1 minute" |
| **Snoozed** | • Circular progress (snooze countdown)<br>• Center: MM:SS remaining<br>• "Zzz" illustration<br>• Dismiss button (ghost) | Title: "Break Snoozed"<br>Subtitle: "Break in {time}"<br>Button: "Dismiss" | Auto-expiry → transitions to **Break** | Dismiss → transitions to **Break** immediately | Progress: "Snooze timer, {time} until break"<br>Button: "Start break now" |

---

### S02 — Settings Screen

| Category | Setting | Control Type | Range / Options | Default | Persistence Key | Accessibility |
|----------|---------|--------------|-----------------|---------|-----------------|---------------|
| **Timer** | Work duration | Number picker (step 1 min) | 5–120 min | 20 min | `work_duration_min` | "Work duration, 20 minutes, adjustable 5 to 120 minutes" |
| | Auto-start next cycle | Toggle | On / Off | On | `auto_start_cycle` | "Automatically start next work cycle after break, on" |
| **Break** | Break duration | Number picker (step 5 sec) | 10–300 sec | 20 sec | `break_duration_sec` | "Break duration, 20 seconds, adjustable 10 to 300 seconds" |
| | Long break duration | Number picker (step 1 min) | 1–30 min | 5 min | `long_break_duration_min` | "Long break duration, 5 minutes, adjustable 1 to 30 minutes" |
| | Long break interval | Number picker (step 1) | 2–10 cycles | 4 cycles | `long_break_interval` | "Long break every 4 cycles, adjustable 2 to 10" |
| **Enforcement** | Strict mode | Toggle | On / Off | Off | `strict_mode` | "Strict mode, off. When on, breaks cannot be skipped" |
| | Lock screen during break | Toggle | On / Off | Off | `lock_screen_break` | "Lock screen during break, off" |
| | Require confirmation to skip | Toggle | On / Off | On | `confirm_skip` | "Confirm before skipping break, on" |
| **Alerts** | Sound enabled | Toggle | On / Off | On | `sound_enabled` | "Play break sounds, on" |
| | Vibration enabled | Toggle | On / Off | On | `vibration_enabled` | "Vibrate on break, on" |
| | Notification channel | Radio group | Silent / Default / Important | Default | `notification_importance` | "Notification importance, default" |
| | Pre-break warning | Toggle + picker | Off / 30s / 1m / 2m | 30 sec | `pre_break_warning_sec` | "Warn before break, 30 seconds" |
| **Appearance** | Theme | Radio group | System / Light / Dark | System | `theme_mode` | "App theme, follow system" |
| | Accent color | Color picker (preset palette) | 8 Material colors | Blue | `accent_color` | "Accent color, blue" |
| | Keep screen on | Toggle | On / Off | On | `keep_screen_on` | "Keep screen on during work, on" |
| **Startup** | Auto-start on boot | Toggle | On / Off | Off | `auto_start_boot` | "Start automatically on device boot, off" |
| | Start minimized | Toggle | On / Off | Off | `start_minimized` | "Start minimized to notification, off" |

---

### S03 — Break Screen (Overlay / Activity)

| State | Visual Elements | Text Content | Primary Action | Secondary Action | Accessibility Labels |
|-------|-----------------|--------------|----------------|------------------|----------------------|
| **Countdown** | • Full-screen circular progress (blue→green gradient)<br>• Large center: SS remaining<br>• "Look 20ft away" illustration (animated eyes)<br>• Skip button (bottom, ghost)<br>• Snooze button (bottom, outlined) | Title: "Break Time"<br>Instruction: "Look at something 20 feet away for 20 seconds"<br>Skip: "Skip break"<br>Snooze: "Snooze 1 minute" | Auto-complete (0:00) → dismiss overlay, return to Main **Working** | Skip → confirm dialog (if enabled) → dismiss<br>Snooze → transitions to **Snooze confirmation** | Progress: "Break timer, {seconds} seconds remaining"<br>Instruction: "Look 20 feet away for 20 seconds"<br>Skip: "Skip this break"<br>Snooze: "Delay break by 1 minute" |
| **Hold-to-skip** | • Countdown UI + hold overlay (semi-transparent)<br>• "Hold to skip" prompt with fill animation<br>• Cancel zone (tap outside) | "Hold to skip break…"<br>Progress ring around button | Hold 2s → skip confirmed → dismiss | Release / tap outside → return to **Countdown** | "Hold to skip break, 2 seconds. Release to cancel." |
| **Snooze confirmation** | • Modal bottom sheet<br>• "Snooze for 1 minute?"<br>• Confirm (primary), Cancel (secondary) | Title: "Snooze Break"<br>Body: "Break will resume in 1 minute"<br>Confirm: "Snooze"<br>Cancel: "Cancel" | Confirm → dismiss overlay, schedule break in 1m, Main → **Snoozed** | Cancel → return to **Countdown** | "Snooze break for 1 minute. Confirm or cancel." |

---

### S04 — Quick Settings Tile

| State | Visual | Label | Tap Action | Long Press Action | Accessibility |
|-------|--------|-------|------------|-------------------|---------------|
| **Active (running)** | • Icon: timer (filled)<br>• Background: accent color (enabled tint)<br>• Badge: "ON" | "Vision 20-20-20: Running" | Toggle service OFF → transitions to **Inactive**, stop timer, cancel notifications | Open Main screen (S01) | "Vision 20-20-20 running. Tap to pause. Long press to open app." |
| **Inactive (idle)** | • Icon: timer (outline)<br>• Background: neutral (disabled tint)<br>• Badge: "OFF" | "Vision 20-20-20: Stopped" | Toggle service ON → transitions to **Active**, start timer from Idle | Open Main screen (S01) | "Vision 20-20-20 stopped. Tap to start. Long press to open app." |

---

### S05 — Glance Widget

#### Small (110×70 dp)

| Element | Spec | State Variants |
|---------|------|----------------|
| Status text | 1 line, 14sp, centered | **Idle**: "Tap to start"<br>**Working**: "{MM:SS} left"<br>**Break**: "Break {SS}s"<br>**Snoozed**: "Snooze {MM:SS}" |
| Action button | Full-width, 32dp height, 12sp | **Idle/Working**: "Start / Pause"<br>**Break**: "Skip"<br>**Snoozed**: "Start break" |
| Tap target | Entire widget | Opens Main screen (S01) |

#### Large (180×110 dp)

| Element | Spec | State Variants |
|---------|------|----------------|
| Title | 1 line, 16sp, bold, top | "Vision 20-20-20" (always visible) |
| Status text | 1 line, 14sp, below title | Same as Small |
| Progress ring | 48dp diameter, behind status | **Working**: work progress<br>**Break**: break progress<br>**Snoozed**: snooze progress<br>**Idle**: empty |
| Action button | Full-width, 36dp height, 14sp | Same labels as Small |
| Tap target | Entire widget | Opens Main screen (S01) |

---

## Component Specs

### Reusable Components

| Component | Variants | States | Usage |
|-----------|----------|--------|-------|
| **CircularProgress** | Primary (blue), Break (green), Snooze (amber), Paused (amber outline) | Indeterminate, Determinate (0–100%), Paused, Complete | S01 (all states), S03 (Countdown), S05 Large |
| **PrimaryButton** (FAB) | Green (start/resume), Amber (pause), Blue (break actions) | Enabled, Pressed, Disabled, Loading | S01 (Idle/Working/Paused), S03 |
| **SecondaryButton** | Ghost (skip/stop), Outlined (snooze) | Enabled, Pressed, Disabled | S01 (Paused/Break/Snoozed), S03 |
| **IconButton** | Gear, Close, Menu | Enabled, Disabled | S01 (gear), S03 (dismiss) |
| **SettingControl** | Toggle, NumberPicker, RadioGroup, ColorPicker | Enabled, Disabled, Error | S02 (all categories) |
| **TileChip** | Active (filled), Inactive (outline) | Enabled, Pressed | S04 |
| **WidgetButton** | Small, Large | Enabled, Pressed | S05 |

### Typography Scale

| Role | Size | Weight | Line Height | Usage |
|------|------|--------|-------------|-------|
| Display (timer) | 64sp | Medium | 1.0 | S01 center, S03 center |
| Title | 24sp | Bold | 1.25 | Screen titles, S05 Large title |
| Body | 16sp | Regular | 1.5 | Subtitles, instructions |
| Button | 14sp | Medium | 1.0 | All button labels |
| Caption | 12sp | Regular | 1.33 | S05 Small status, metadata |
| Overline | 10sp | Medium | 1.5 | Badges, chip labels |

### Color Tokens (Light / Dark)

| Token | Light | Dark | Usage |
|-------|-------|------|-------|
| `primary` | #1976D2 | #90CAF9 | Primary buttons, active progress |
| `primaryContainer` | #BBDEFB | #1565C0 | Button backgrounds |
| `secondary` | #388E3C | #81C784 | Break progress, success |
| `tertiary` | #F57C00 | #FFB74D | Snooze, paused, warnings |
| `error` | #D32F2F | #EF5350 | Destructive actions (stop) |
| `surface` | #FFFFFF | #1E1E1E | Screen backgrounds |
| `surfaceVariant` | #F5F5F5 | #2C2C2C | Cards, sheets, widget bg |
| `onSurface` | #1C1B1F | #E6E1E5 | Primary text |
| `onSurfaceVariant` | #49454F | #CAC4D0 | Secondary text, icons |
| `outline` | #79747E | #938F99 | Dividers, outlined buttons |

---

## Interaction Flows

### Flow 1: Start → Work → Break → Work (Happy Path)

```mermaid
flowchart TD
    A[Idle] -->|Tap Start| B[Working]
    B -->|Timer expires| C[Break Screen: Countdown]
    C -->|Auto-complete| B
    B -->|Long break interval| D[Break Screen: Long Break]
    D -->|Auto-complete| B
    B -->|Tap Pause| E[Working Paused]
    E -->|Tap Resume| B
    E -->|Tap Stop| A
```

**Transitions:**
- Idle → Working: Immediate, circular progress animates 0→100% over work duration
- Working → Break: System overlay appears (no activity transition), haptic + sound
- Break → Working: Overlay dismisses, Main screen resumes Working state
- Working → Paused: Progress ring pauses, FAB switches to Resume
- Paused → Working: Progress resumes from current value

---

### Flow 2: Break Interactions (Skip / Snooze)

```mermaid
flowchart TD
    A[Break: Countdown] -->|Tap Skip| B{Confirm skip enabled?}
    B -->|Yes| C[Confirm Dialog]
    C -->|Confirm| D[Return to Working]
    C -->|Cancel| A
    B -->|No| D
    A -->|Tap Snooze| E[Snooze Confirmation Sheet]
    E -->|Confirm| F[Dismiss overlay, Main→Snoozed]
    E -->|Cancel| A
    F -->|Snooze timer expires| G[Break: Countdown]
    F -->|Tap Dismiss on Snoozed| G
```

**Details:**
- Skip confirmation: Material AlertDialog, "Skip this break?" / "Skip" / "Cancel"
- Snooze confirmation: BottomSheet, "Snooze for 1 minute?" / "Snooze" / "Cancel"
- Hold-to-skip: Long press Skip button (2s), visual fill ring, release to cancel
- Accessibility: All actions announced via TalkBack, hold-to-skip has custom action

---

### Flow 3: Settings → Persistence → App Behavior

```mermaid
flowchart TD
    A[Settings Screen] -->|Change any setting| B[Write to DataStore]
    B -->|Flow emits| C[SettingsRepository]
    C -->|Observe in| D[TimerEngine / NotificationManager / WidgetUpdater]
    D -->|Reconfigure| E[Live behavior change]
    E -.->|Boot| F[Auto-start on boot?]
    F -->|Yes| G[Start service, schedule first work]
    F -->|No| H[Wait for user action]
```

**Persistence:**
- DataStore (Preferences) — synchronous reads, coroutine writes
- Keys prefixed by category: `timer_`, `break_`, `enforcement_`, `alerts_`, `appearance_`, `startup_`
- Migration: versioned schema, defaults applied on missing keys

---

### Flow 4: Quick Settings Tile ↔ Main Screen

```mermaid
flowchart LR
    A[Tile: Inactive] -->|Tap| B[Tile: Active]
    B -->|Tap| A
    A -->|Long press| C[Main Screen: Idle]
    B -->|Long press| D[Main Screen: Working/Paused]
    C -->|Start| D
    D -->|Stop| C
```

**Sync:**
- Tile state mirrors `TimerEngine.isRunning` via `StateFlow`
- Tile tap → `TimerEngine.toggle()` (suspends/resumes coroutine)
- Long press → `PendingIntent` to `MainActivity` with action `OPEN_MAIN`

---

### Flow 5: Glance Widget Updates

```mermaid
flowchart TD
    A[TimerEngine state change] --> B[WidgetUpdater.updateAll()]
    B --> C[GlanceAppWidget.update()]
    C --> D[Render Small + Large]
    D --> E[Broadcast AppWidgetManager]
    E --> F[Home screen refresh]
```

**Update triggers:**
- Timer tick (every second during Working/Break/Snoozed) → throttle to 1s
- State change (Idle↔Working↔Break↔Snoozed) → immediate
- Settings change affecting durations → immediate
- Boot / locale / timezone change → full rebuild

**Button actions:**
- Widget button tap → `PendingIntent` with action `TOGGLE_TIMER` (mirrors Quick Settings tap)
- Widget body tap → `PendingIntent` with action `OPEN_MAIN` (mirrors long press)

---

## Accessibility Checklist

| Screen | TalkBack Labels | Touch Target ≥48dp | Color Contrast ≥4.5:1 | Focus Order | Live Regions |
|--------|-----------------|-------------------|----------------------|-------------|--------------|
| S01 Main | ✅ All states | ✅ FAB 56dp, buttons 48dp | ✅ Primary/onSurface | ✅ Top→bottom | ✅ Timer announcements |
| S02 Settings | ✅ Each control | ✅ List items 56dp | ✅ Standard Material | ✅ Category groups | ❌ Not needed |
| S03 Break | ✅ Countdown, buttons | ✅ Full-screen touch | ✅ Overlay on surface | ✅ Modal trap | ✅ Countdown announcements |
| S04 Tile | ✅ State + action | ✅ System tile size | ✅ System enforced | ❌ N/A | ❌ N/A |
| S05 Widget | ✅ Button + status | ✅ Full widget | ✅ Surface/onSurface | ❌ N/A | ❌ N/A |

---

## Responsive Breakpoints

| Screen | Width Range | Adaptations |
|--------|-------------|-------------|
| S01 Main | <360dp (compact) | Reduce timer display to 48sp, FAB 48dp, stack skip/snooze vertically |
| S01 Main | 360–600dp (phone) | Standard layout |
| S01 Main | >600dp (tablet/foldable) | Center card 400dp max width, side padding, landscape: split view (timer + controls) |
| S02 Settings | All | Single pane, ListView; >600dp: two-pane (categories rail + detail) |
| S03 Break | All | Full-screen overlay, lock orientation to portrait |
| S05 Widget | Fixed | Small 110×70, Large 180×110 (Glance standard sizes) |

---

## Animation Specs

| Transition | Duration | Easing | Details |
|------------|----------|--------|---------|
| Idle → Working (progress start) | 600ms | easeOutCubic | Ring 0→100%, FAB morph Start→Pause |
| Working → Paused | 200ms | easeInOut | Ring pause pulse, FAB swap |
| Paused → Working | 200ms | easeInOut | Ring resume, FAB swap |
| Working → Break (overlay enter) | 300ms | easeOutCubic | Scale 0.95→1.0, fade in 0→1 |
| Break → Working (overlay exit) | 200ms | easeInCubic | Scale 1.0→0.95, fade 1→0 |
| Snooze sheet enter/exit | 250ms | Material standard | Bottom sheet slide |
| Tile state toggle | 150ms | easeInOut | Background color cross-fade |
| Widget progress ring | 1000ms/step | linear | Per-second tick, smooth sweep |

---

## Non-Goals (Explicit)

- No onboarding/tutorial screens (out of scope)
- No statistics/history screen (v2)
- No multi-device sync (v2)
- No custom break activities (stretch)
- No Wear OS companion (separate effort)
- No landscape-specific Main layout (tablet only)