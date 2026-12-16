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
| **Break** | • Circular progress (break countdown)<br>• Center: MM:SS remaining<br>• "Look away" illustration<br>• Skip button (ghost)<br>• Snooze button (outlined) | Title: "Break Time" / "Long Break"<br>Subtitle: "Look 20 feet away for 20 seconds" / suggestion or long idea<br>Skip: "Skip"<br>Snooze: "Snooze 1m" | Auto-complete → returns to **Working** | Skip → returns to **Working**<br>Snooze → transitions to **Snoozed** | Progress: "Break timer, {time} remaining"<br>Skip: "Skip this break"<br>Snooze: "Delay break by {snoozeMinutes} minutes" |
| **Snoozed** | • Circular progress (snooze countdown)<br>• Center: MM:SS remaining<br>• "Zzz" illustration<br>• Dismiss button (ghost) | Title: "Break Snoozed"<br>Subtitle: "Break in {time}"<br>Button: "Dismiss" | Auto-expiry → transitions to **Break** | Dismiss → transitions to **Break** immediately | Progress: "Snooze timer, {time} until break"<br>Button: "Start break now" |

---

### S02 — Settings Screen

| Category | Setting | Control Type | Range / Options | Default | Persistence Key | Accessibility |
|----------|---------|--------------|-----------------|---------|-----------------|---------------|
| **Timer** | Work duration | Option picker | 10–30 min | 20 min | `work_duration_minutes` | "Work duration, 20 minutes" |
| **Break** | Break duration | Option picker | 15–60 sec | 20 sec | `rest_duration_seconds` | "Break duration, 20 seconds" |
| | Long breaks | Toggle | On / Off | Off | `long_breaks_enabled` | "Long breaks, off" |
| | Long break interval | Option picker (shown when long breaks on) | 2–6 cycles | 3 cycles | `long_break_interval_cycles` | "Long break interval, 3 cycles" |
| | Long break duration | Option picker (shown when long breaks on) | 1–15 min | 5 min | `long_break_duration_minutes` | "Long break duration, 5 minutes" |
| | Break suggestions | Toggle | On / Off | On | `break_suggestions_enabled` | "Break suggestions, on" |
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
| **Countdown** | • Full-screen circular progress (blue→green gradient)<br>• Large center: SS remaining (long break: MM:SS)<br>• "Look 20ft away" illustration (animated eyes)<br>• Skip button (bottom, ghost)<br>• Snooze button (bottom, outlined) | Title: "Rest Your Eyes" (long: "Long Break")<br>Instruction: fixed 20-20-20 guidance plus optional rotating suggestion; long break shows idea title + body or fallback when suggestions off<br>Skip: "Skip break"<br>Snooze: "Snooze {snoozeMinutes} minutes" (pref, default 5, range 1–10) | Auto-complete (0:00) → dismiss overlay, return to Main **Working** | Skip: non-strict = plain tap → complete break + dismiss; strict = 2 s hold (TalkBack: confirm dialog) → complete break<br>Snooze → immediate snooze with the `snoozeMinutes` pref (no sheet/dialog) | Progress: "Break timer, {time} remaining"<br>Instruction: "Look 20 feet away for 20 seconds"<br>Skip: "Skip this break"<br>Snooze: "Delay break by {snoozeMinutes} minutes" |
| **Hold-to-skip** | • Countdown UI + hold affordance on the Skip button<br>• "Hold to skip" prompt with fill animation<br>• No cancel zone: releasing early cancels the hold | "Hold to skip break…"<br>Progress ring around button | Hold 2s → skip confirmed → dismiss | Release before 2s → hold cancels → stays on **Countdown** | "Hold to skip break, 2 seconds. Release to cancel." |
| **Snooze (immediate)** | • No sheet or dialog: the Snooze button acts immediately<br>• Label renders the `snoozeMinutes` pref | Snooze: "Snooze {snoozeMinutes} minutes" | Tap Snooze → service snooze (`snoozeMinutes` pref) → dismiss overlay, Main → **Snoozed**; break resumes after the snooze | — | "Delay break by {snoozeMinutes} minutes" |

---

### S04 — Quick Settings Tile

| State | Visual | Label | Tap Action | Accessibility |
|-------|--------|-------|------------|---------------|
| **Active (running)** | • Icon: `ic_stat_vision` (single icon for both states)<br>• Tile state: `STATE_ACTIVE` | "Vision 20-20-20: Running" | `BreakActionPolicy.tapAction()` / `TimerCommands.toggle()` → service resolves (pause/resume/complete per state; strict break opens break screen) | "Vision 20-20-20 running. Tap to toggle." |
| **Inactive (idle)** | • Icon: `ic_stat_vision` (same single icon)<br>• Tile state: `STATE_INACTIVE` (paused Working also maps here) | "Vision 20-20-20: Stopped" | `TimerCommands.toggle()` → start fresh session from Idle | "Vision 20-20-20 stopped. Tap to start." |

There is **no long-press action** on the tile (no long-press handling in code; the platform default applies). `onStartListening()` only collects `timerStatus` + the strict-mode pref.

---

### S05 — Glance Widget

#### Small (110×70 dp)

| Element | Spec | State Variants |
|---------|------|----------------|
| Status text | 1 line, 14sp, centered | **Idle**: "Tap to start"<br>**Working**: "{MM:SS} left"<br>**Break**: "Rest eyes: {SS}s"<br>**Long break**: "Long break: {MM:SS}"<br>**Snoozed**: "Snooze {MM:SS}" |
| Action button | Full-width, 32dp height, 12sp | **Idle/Working**: "Start / Pause"<br>**Break (non-strict)**: "Skip" (toggle completes the break)<br>**Break (strict)**: "Open" → opens the break screen (does NOT skip)<br>**Snoozed**: "Start break" |
| Tap target | Button only (no clickable body; title row hidden at small height) | Button → toggle callback / open-break (strict); no body tap target |

#### Large (180×110 dp)

| Element | Spec | State Variants |
|---------|------|----------------|
| Title | 1 line, 16sp, bold, top | "Vision 20-20-20" (shown only when height ≥ large; hidden at small) |
| Status text | 1 line, 14sp, below title | Same as Small |
| Action button | Full-width, 36dp height, 14sp | Same labels as Small (incl. strict "Open") |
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
    F -->|Tap Snoozed button Rest Now| G
```

**Details:**
- Non-strict skip: plain tap on Skip completes the break immediately (no confirmation setting exists)
- Strict hold-to-skip: press-and-hold Skip for 2 s (`HOLD_TO_SKIP_MS`); releasing early cancels the hold
- Strict TalkBack path only: the accessibility click action opens the skip confirmation ("Skip this break?" / "Skip" / "Cancel") — this is the strict-mode path, not the regular tap path
- Snooze: immediate on tap (service snooze with the `snoozeMinutes` pref); there is no snooze confirmation sheet
- Snoozed is not dismissed by a Dismiss tap: its widget button is labelled "Rest Now" and sends the toggle, which the service resolves to `triggerBreak()` (fresh break)
- Accessibility: All actions announced via TalkBack

---

### Flow 3: Settings → Persistence → App Behavior

```mermaid
flowchart TD
    A[Settings Screen] -->|Change any setting| B[Write to DataStore]
    B -->|Flow emits| C[DataStorePreferencesRepository]
    C -->|Observe in| D[TimerSessionController / MainViewModel / BreakViewModel / TimerPresentation]
    D -->|Reconfigure| E[Live behavior change]
    E -.->|Boot| F[Auto-start on boot?]
    F -->|Yes| G[Start service, schedule first work]
    F -->|No| H[Wait for user action]
```

**Persistence:**
- DataStore (Preferences) via `DataStorePreferencesRepository` (the `PreferencesRepository` adapter): reads are a `Flow<UserPreferences>` (`preferencesFlow`, collected with `first()`/collect — never synchronous reads); writes are suspend DataStore edits, coerced to `PreferenceLimits` at read and write
- Keys are plain snake_case field names — no category prefixes: `work_duration_minutes`, `rest_duration_seconds`, `natural_break_minutes`, `snooze_minutes`, `enforcement_mode`, `strict_mode`, `sound_enabled`, `vibration_enabled`, `vibration_intensity`, `app_theme`, `start_on_boot`, `long_breaks_enabled`, `long_break_interval_cycles`, `long_break_duration_minutes`, `break_suggestions_enabled`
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
- While listening, the tile collects `AppContainer.timerStateStore.state` (and the fail-closed strict-mode pref) and maps it through `TileStatusMapper` to `STATE_ACTIVE`/`STATE_INACTIVE`
- Tile tap → `BreakActionPolicy.tapAction()`: strict break opens the break screen, otherwise `TimerCommands.toggle()` (service resolves after restore)
- No long-press handling in code (platform default applies)

---

### Flow 5: Glance Widget Updates

```mermaid
flowchart TD
    A[Engine state change in TimerSessionController] --> B[BreakDeliveryCoordinator 5s-throttled widget update]
    B --> C[VisionGlanceWidget().updateAll()]
    C --> D[provideGlance samples AppContainer.timerStateStore.state every 5s + re-reads prefs]
    D --> E[Render Small + Large via TimerPresentation]
```

**Update triggers:**
- State/status change in `TimerSessionController`/`BreakDeliveryCoordinator` → `VisionGlanceWidget().updateAll(context)`, throttled to 5 s (`WIDGET_UPDATE_INTERVAL_MS`); the widget samples `AppContainer.timerStateStore.state` at the same 5 s interval (NOT a 1 s throttle — per-second ticks do not repaint the widget)
- Prefs are re-read on each `provideGlance` (500 ms timeout, strict-safe fallback), so strict/theme changes appear on the next update
- No boot/locale/timezone "full rebuild" trigger exists in code; `vision_widget_info.xml` sets `updatePeriodMillis=0` (no periodic system refresh). There is no `WidgetUpdater`/broadcast pipeline (`WidgetUpdater` does not exist in src)

**Button actions:**
- Widget button tap → `BreakActionPolicy.tapAction()`: in strict mode during `RestBreak` the button opens the break screen via `actionStartActivity(container.appNavigation.breakIntent())`; otherwise Glance `WidgetToggleActionCallback.onAction` → `TimerCommands.toggle(context)` (in `Snoozed` the toggle resolves to `triggerBreak()`). There is NO `TOGGLE_TIMER` PendingIntent/action anywhere in code
- Title-row tap (large size only, when the title row is shown) → `MainActivity` via `actionStartActivity`. The widget body itself has NO tap target (body tap is a no-op); there is NO `OPEN_MAIN` PendingIntent/action (zero hits in src) and nothing mirrors a tile long press (the tile has no long-press handling either)

---

## Accessibility Checklist

| Screen | TalkBack Labels | Touch Target ≥48dp | Color Contrast ≥4.5:1 | Focus Order | Live Regions |
|--------|-----------------|-------------------|----------------------|-------------|--------------|
| S01 Main | ✅ All states | ✅ FAB 56dp, buttons 48dp | ✅ Primary/onSurface | ✅ Top→bottom | ✅ Timer announcements |
| S02 Settings | ✅ Each control | ✅ List items 56dp | ✅ Standard Material | ✅ Category groups | ❌ Not needed |
| S03 Break | ✅ Countdown, buttons | ✅ Full-screen touch | ✅ Overlay on surface | ✅ Modal trap | ✅ Countdown announcements |
| S04 Tile | ✅ State + action | ✅ System tile size | ✅ System enforced | ❌ N/A | ❌ N/A |
| S05 Widget | ✅ Button + status | ✅ Button + title row (large only); body not tappable | ✅ Surface/onSurface | ❌ N/A | ❌ N/A |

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
| Tile state toggle | 150ms | easeInOut | Background color cross-fade |

---

## Non-Goals (Explicit)

- No onboarding/tutorial screens (out of scope)
- No statistics/history screen (v2)
- No multi-device sync (v2)
- No custom break activities (stretch)
- No Wear OS companion (separate effort)
- No landscape-specific Main layout (tablet only)