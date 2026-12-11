# Screen Specs & State Tables

## Screen Inventory

| Screen ID | Screen Name | Type | Entry Points | Exit Points |
|-----------|-------------|------|--------------|-------------|
| S01 | Main Screen | Primary Activity | App launch, Quick Settings tile, Glance widget, Notification tap | Settings (nav), Break overlay (auto), Background (home) |
| S02 | Settings Screen | Secondary Activity | Main screen (gear icon), Deep link | Main screen (back/up) |
| S03 | Break Screen | Full-screen Overlay / Activity | Timer expiry (auto), Main screen (skip break) | Main screen (complete/skip/snooze) |
| S04 | Quick Settings Tile | System Tile | Notification shade (swipe down) | Toggle service (tap; no long-press handling) |
| S05 | Glance Widget | Home Screen Widget | Home screen (pin) | Tap button → Main screen, Tap elsewhere → Main screen |

---

## State Tables

### S01 — Main Screen

| State | Visual Elements | Text Content | Primary Action | Secondary Action | Accessibility Labels |
|-------|-----------------|--------------|----------------|------------------|----------------------|
| **Idle** | • Large circular progress (0%)<br>• Center: "20:00"<br>• Start button (green, FAB)<br>• Gear icon (top-right) | Title: "Vision 20-20-20"<br>Subtitle: "Ready to protect your eyes"<br>Button: "Start" | Start session → transitions to **Working** | Settings (gear) → opens S02 | Progress: "Work timer, not started"<br>Button: "Start 20 minute work session"<br>Settings: "Open settings" |
| **Working** | • Circular progress (counting down)<br>• Center: MM:SS remaining<br>• Pause button (amber, FAB)<br>• Gear icon (disabled) | Title: "Working"<br>Subtitle: "Next break in {time}"<br>Button: "Pause" | Pause → transitions to **Working (paused)** | None (gear disabled during active session) | Progress: "Work timer, {time} remaining"<br>Button: "Pause work session" |
| **Working (paused)** | • Circular progress (paused, amber ring)<br>• Center: MM:SS remaining<br>• Resume button (green, FAB)<br>• Stop button (ghost, below FAB)<br>• Gear icon (disabled) | Title: "Paused"<br>Subtitle: "Work session paused"<br>Primary: "Resume"<br>Secondary: "Stop" | Resume → transitions to **Working** | Stop → transitions to **Idle** | Progress: "Work timer paused, {time} remaining"<br>Primary: "Resume work session"<br>Secondary: "Stop and reset session" |
| **Break** | • Circular progress (break countdown)<br>• Center: MM:SS remaining<br>• "Look away" illustration<br>• Skip button (ghost)<br>• Snooze button (outlined) | Title: "Break Time"<br>Subtitle: "Look 20 feet away for 20 seconds"<br>Skip: "Skip"<br>Snooze: "Snooze 1m" | Auto-complete → returns to **Working** | Skip → returns to **Working**<br>Snooze → transitions to **Snoozed** | Progress: "Break timer, {time} remaining"<br>Skip: "Skip this break"<br>Snooze: "Delay break by {snoozeMinutes} minutes" |
| **Snoozed** | • Circular progress (snooze countdown)<br>• Center: MM:SS remaining<br>• "Zzz" illustration<br>• Dismiss button (ghost) | Title: "Break Snoozed"<br>Subtitle: "Break in {time}"<br>Button: "Dismiss" | Auto-expiry → transitions to **Break** | Dismiss → transitions to **Break** immediately | Progress: "Snooze timer, {time} until break"<br>Button: "Start break now" |

---

### S02 — Settings Screen

| Category | Setting | Control Type | Range / Options | Default | Persistence Key | Accessibility |
|----------|---------|--------------|-----------------|---------|-----------------|---------------|
| **Timer** | Work duration | Option picker | 10–30 min | 20 min | `work_duration_minutes` | "Work duration, 20 minutes" |
| **Break** | Break duration | Option picker | 15–60 sec | 20 sec | `rest_duration_seconds` | "Break duration, 20 seconds" |
| | Natural break threshold | Option picker | 2–15 min | 5 min | `natural_break_minutes` | "Natural break, 5 minutes" |
| | Snooze duration | Option picker | 1–10 min | 5 min | `snooze_minutes` | "Snooze, 5 minutes" |
| **Enforcement** | Enforcement mode | Radio group | `BLOCKER_OVERLAY` / `NOTIFICATION_ONLY` | `BLOCKER_OVERLAY` | `enforcement_mode` | "Enforcement mode, blocker overlay" |
| | Strict mode | Toggle | On / Off | Off | `strict_mode` | "Strict mode, off. When on, breaks require a hold to skip" |
| **Alerts** | Sound enabled | Toggle | On / Off | On | `sound_enabled` | "Play break sounds, on" |
| | Vibration enabled | Toggle | On / Off | On | `vibration_enabled` | "Vibrate on break, on" |
| **Appearance** | Theme | Radio group | `OLED_BLACK` / `DARK` / `LIGHT` | `OLED_BLACK` | `app_theme` | "App theme, OLED black" |
| **Startup** | Auto-start on boot | Toggle | On / Off | Off | `start_on_boot` | "Start automatically on device boot, off" |

---

### S03 — Break Screen (Overlay / Activity)

| State | Visual Elements | Text Content | Primary Action | Secondary Action | Accessibility Labels |
|-------|-----------------|--------------|----------------|------------------|----------------------|
| **Countdown** | • Full-screen circular progress (blue→green gradient)<br>• Large center: SS remaining<br>• "Look 20ft away" illustration (animated eyes)<br>• Skip button (bottom, ghost)<br>• Snooze button (bottom, outlined) | Title: "Break Time"<br>Instruction: "Look at something 20 feet away for 20 seconds"<br>Skip: "Skip break"<br>Snooze: "Snooze {snoozeMinutes} minutes" (pref, default 5, range 1–10) | Auto-complete (0:00) → dismiss overlay, return to Main **Working** | Skip: non-strict = plain tap → complete break + dismiss; strict = 2 s hold (TalkBack: confirm dialog) → complete break<br>Snooze → immediate snooze with the `snoozeMinutes` pref (no sheet/dialog) | Progress: "Break timer, {seconds} seconds remaining"<br>Instruction: "Look 20 feet away for 20 seconds"<br>Skip: "Skip this break"<br>Snooze: "Delay break by {snoozeMinutes} minutes" |
| **Hold-to-skip** | • Countdown UI + hold overlay (semi-transparent)<br>• "Hold to skip" prompt with fill animation<br>• Cancel zone (tap outside) | "Hold to skip break…"<br>Progress ring around button | Hold 2s → skip confirmed → dismiss | Release / tap outside → return to **Countdown** | "Hold to skip break, 2 seconds. Release to cancel." |
| **Snooze (immediate)** | • No sheet or dialog: the Snooze button acts immediately<br>• Label renders the `snoozeMinutes` pref | Snooze: "Snooze {snoozeMinutes} minutes" | Tap Snooze → service snooze (`snoozeMinutes` pref) → dismiss overlay, Main → **Snoozed**; break resumes after the snooze | — | "Delay break by {snoozeMinutes} minutes" |

---

### S04 — Quick Settings Tile

| State | Visual | Label | Tap Action | Accessibility |
|-------|--------|-------|------------|---------------|
| **Active (running)** | • Icon: timer (filled)<br>• Background: accent color (enabled tint)<br>• Badge: "ON" | "Vision 20-20-20: Running" | `VisionTimerService.toggle()` → service resolves (pause/resume/complete per state) | "Vision 20-20-20 running. Tap to toggle." |
| **Inactive (idle)** | • Icon: timer (outline)<br>• Background: neutral (disabled tint)<br>• Badge: "OFF" | "Vision 20-20-20: Stopped" | `VisionTimerService.toggle()` → start fresh session from Idle | "Vision 20-20-20 stopped. Tap to start." |

There is **no long-press action** on the tile (no long-press handling in code; the platform default applies). `onStartListening()` only collects `timerStatus` + the strict-mode pref.

---

### S05 — Glance Widget

#### Small (110×70 dp)

| Element | Spec | State Variants |
|---------|------|----------------|
| Status text | 1 line, 14sp, centered | **Idle**: "Tap to start"<br>**Working**: "{MM:SS} left"<br>**Break**: "Break {SS}s"<br>**Snoozed**: "Snooze {MM:SS}" |
| Action button | Full-width, 32dp height, 12sp | **Idle/Working**: "Start / Pause"<br>**Break (non-strict)**: "Skip" (toggle completes the break)<br>**Break (strict)**: "Open break" → opens the break screen (does NOT skip)<br>**Snoozed**: "Start break" |
| Tap target | Button only (no clickable body; title row hidden at small height) | Button → toggle callback / open-break (strict); no body tap target |

#### Large (180×110 dp)

| Element | Spec | State Variants |
|---------|------|----------------|
| Title | 1 line, 16sp, bold, top | "Vision 20-20-20" (shown only when height ≥ large; hidden at small) |
| Status text | 1 line, 14sp, below title | Same as Small |
| Action button | Full-width, 36dp height, 14sp | Same labels as Small (incl. strict "Open break") |
| Tap target | Title row only (clickable → Main screen S01); button per above; widget body otherwise not clickable | Title tap → MainActivity; button → toggle / open-break |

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
    A[Break: Countdown] -->|Tap Skip (non-strict)| D[Return to Working]
    A -->|Hold Skip 2s (strict)| D
    A -->|TalkBack Skip (strict)| C[Skip Confirmation Dialog]
    C -->|Confirm| D
    C -->|Cancel| A
    A -->|Tap Snooze| F[Dismiss overlay, Main→Snoozed]
    F -->|Snooze timer expires| G[Break: Countdown]
    F -->|Tap Dismiss on Snoozed| G
```

**Details:**
- Non-strict skip: plain tap on Skip completes the break immediately (no confirmation setting exists)
- Strict hold-to-skip: press-and-hold Skip for 2 s (`HOLD_TO_SKIP_MS`); releasing early cancels the hold
- Strict TalkBack path only: the accessibility click action opens the skip confirmation ("Skip this break?" / "Skip" / "Cancel") — this is the strict-mode path, not the regular tap path
- Snooze: immediate on tap (service snooze with the `snoozeMinutes` pref); there is no snooze confirmation sheet
- Accessibility: All actions announced via TalkBack

---

### Flow 3: Settings → Persistence → App Behavior

```mermaid
flowchart TD
    A[Settings Screen] -->|Change any setting| B[Write to DataStore]
    B -->|Flow emits| C[PreferencesRepositoryImpl]
    C -->|Observe in| D[TimerEngine / NotificationManager / WidgetUpdater]
    D -->|Reconfigure| E[Live behavior change]
    E -.->|Boot| F[Auto-start on boot?]
    F -->|Yes| G[Start service, schedule first work]
    F -->|No| H[Wait for user action]
```

**Persistence:**
- DataStore (Preferences) via `PreferencesRepositoryImpl`: reads are a suspend `Flow<UserPreferences>` (`preferencesFlow`, collected with `first()`/collect — never synchronous reads); writes are suspend DataStore edits, coerced to `PreferenceLimits` at read and write
- Keys are the plain snake_case field names — no category prefixes: `work_duration_minutes`, `rest_duration_seconds`, `natural_break_minutes`, `snooze_minutes`, `enforcement_mode`, `strict_mode`, `sound_enabled`, `vibration_enabled`, `app_theme`, `start_on_boot`
- No schema version: each key is read with its own default (`?:` fallback) and clamped to its limit range on every read

---

### Flow 4: Quick Settings Tile ↔ Main Screen

```mermaid
flowchart LR
    A[Tile: Inactive] -->|Tap| B[Tile: Active]
    B -->|Tap| A
    A -->|Start (toggle)| D[Main Screen: Working/Paused]
    D -->|Stop| A
```

**Sync:**
- While listening, the tile collects `VisionTimerService.timerStatus` (and the strict-mode pref) and mirrors it to `STATE_ACTIVE`/`STATE_INACTIVE`
- Tile tap → `VisionTimerService.toggle()` (service resolves after restore; in strict mode during a break the tap opens the break screen instead)
- No long-press handling in code (platform default applies)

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