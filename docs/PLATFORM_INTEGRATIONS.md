# Platform Integration Specs

> **Status**: Draft  
> **Owner**: Vision 20-20-20 Team  
> **Last Updated**: 2026-12-04  
> **Related**: [API_CONTRACTS.md](./API_CONTRACTS.md)

---

## 1. Integration Inventory

| # | Surface | Type | Entry Point | Key Permission | Fallback |
|---|---------|------|-------------|----------------|----------|
| 1 | Quick Settings Tile | System UI | `VisionTileService` | `BIND_QUICK_SETTINGS_TILE` | MainActivity (when toggle start is denied) |
| 2 | Glance Widget | AppWidget | `VisionWidgetReceiver` | `BIND_APPWIDGET` | MainActivity (title-row tap, large size only) |
| 3 | Overlay | SYSTEM_ALERT_WINDOW | `OverlayManager` (`OverlayStatusAdapter` + `OverlayWindowHost`, injected `OverlayViewFactory`; coordinated by `BreakDeliveryCoordinator`/`TimerSessionController`) | `SYSTEM_ALERT_WINDOW` | Break notification (full-screen intent) |
| 4 | Notifications | NotificationManager | `NotificationHelper` + `NotificationContentFactory`/`NotificationActionFactory` + injected `NotificationTargets` (`AppNavigation`); channel/ID constants in `domain/port/NotificationChannels` | `POST_NOTIFICATIONS` | — |
| 5 | Boot & Background | BroadcastReceiver + Service | `BootReceiver` → `VisionTimerService` | `RECEIVE_BOOT_COMPLETED` | Manual start |
| 6 | Battery Optimization | Settings Intent | `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` | — (no permission; settings intent) | User-initiated |

---

## 2. Spec per Surface

### 2.1 Quick Settings Tile

| Attribute | Specification |
|-----------|---------------|
| **Service Class** | `VisionTileService` extending `TileService` |
| **Icon** | Single icon `@drawable/ic_stat_vision` for both states |
| **Label** | "Vision 20-20-20" (string resource `tile_name`) |
| **States** | `STATE_ACTIVE` / `STATE_INACTIVE` only (no `STATE_UNAVAILABLE`) |
| **Tap Action** | `BreakActionPolicy.tapAction()`: strict break opens `BreakActivity`, otherwise `TimerCommands.toggle()` (no broadcast action) |
| **Long Press** | No long-press handling in code (`onStartListening()` collects `AppContainer.timerStateStore.state` + fail-closed strict-mode pref) |
| **Update Frequency** | Push on state change: the tile collects the shared state store while listening and calls `Tile#updateTile()`; no periodic refresh |
| **State Source** | `AppContainer.timerStateStore.state` mapped through `TileStatusMapper`, which consumes shared `StatusPresentation`/`TimeFormatter` from `domain/timer` |

**State Transition Diagram**

```
INACTIVE ──tap──▶ ACTIVE ──tap──▶ INACTIVE
```

---

### 2.2 Glance Widget

| Attribute | Specification |
|-----------|---------------|
| **Receiver** | `VisionWidgetReceiver` extending `GlanceAppWidgetReceiver` |
| **Sizes** | `SMALL` 110×70 dp, `LARGE` 180×110 dp (`vision_widget_info.xml`: min 140×70 dp, target 2×1 cell) |
| **Small Layout** | Optional title row only when height ≥ large (so absent here) + status text + ONE action button (no circular progress) |
| **Large Layout** | Optional title row + status text + ONE action button (no session count/streak/secondary Skip) |
| **State Source** | `AppContainer.timerStateStore.state`, sampled at `WidgetUpdater.UPDATE_INTERVAL_MS` (5 s); `BreakDeliveryCoordinator` calls injected `WidgetUpdater` (`GlanceWidgetUpdater`) on state change (throttled); labels from `TimerPresentation` using shared `StatusPresentation` |
| **Button Logic** | `BreakActionPolicy.tapAction(strictMode, status)`: `OPEN_BREAK_SCREEN → actionStartActivity(container.appNavigation.breakIntent())` else `actionRunCallback<WidgetToggleActionCallback>()` → `TimerCommands.toggle()` |
| **Update Throttling** | State-driven: `BreakDeliveryCoordinator` requests Glance update on state change (5 s throttle via `WidgetUpdater.UPDATE_INTERVAL_MS`); no periodic refresh |
| **Deep Link** | Only the title row (large size, when shown) is clickable → `container.appNavigation.mainIntent()`; button uses the callback above; widget body itself is not clickable |

**Size Variants**

| Size | Dimensions | Max Content | Min API |
|------|------------|-------------|---------|
| Small | 110×70 dp | Status text + 1 button | 26 (app minSdk) |
| Large | 180×110 dp | Title row (if it fits) + status text + 1 button | 26 (app minSdk) |

---

### 2.3 Overlay (SYSTEM_ALERT_WINDOW)

| Attribute | Specification |
|-----------|---------------|
| **Service** | Plain `OverlayManager` implementing `BreakOverlay`, composed of `OverlayStatusAdapter` (state) and `OverlayWindowHost` (WindowManager), driven by `BreakDeliveryCoordinator` (not a `Service`) |
| **Window Type** | Always `TYPE_APPLICATION_OVERLAY` (no `TYPE_PHONE` fallback) |
| **Flags** | `FLAG_LAYOUT_IN_SCREEN \| FLAG_KEEP_SCREEN_ON` |
| **Layout** | Injected `OverlayViewFactory` (wired in `AppContainer` to `ui/overlay/BreakOverlayView.kt`), producing a `ComposeView` with `OverlayLifecycleOwner` |
| **LifecycleOwner** | Custom `OverlayLifecycleOwner` in `OverlayWindowHost` implementing `LifecycleOwner` + `SavedStateRegistryOwner` |
| **Config Changes** | `onConfigurationChanged()` → `OverlayWindowHost.updateLayout()` (`windowManager.updateViewLayout(view, view.layoutParams)`, no `recompose()`); on failure the stale overlay is dismissed |
| **Permission Gate** | `Settings.canDrawOverlays(context)`; if false → silent return from `showBreakOverlay()`; delivery falls back to the break notification |
| **Dismiss** | `dismissOverlay()` when the break completes/snoozes, controller stops/destroys, or the overlay becomes invalid; no swipe-down gesture and no `ACTION_DISMISS_OVERLAY` broadcast in code |
| **Z-Order** | Not shown while the keyguard is locked (break notification delivers the break instead); otherwise above apps via `TYPE_APPLICATION_OVERLAY` |

**Overlay Lifecycle**

```
showBreakOverlay(OverlayPresentation, onSkip, onSnooze) → OverlayStatusAdapter.update → check permission (silent return if denied) → OverlayWindowHost.attach via OverlayViewFactory → addView(WindowManager)
         ↓
updateCountdown(remainingSeconds) on tick; onConfigurationChanged → updateLayout
         ↓
dismissOverlay → disposeComposition + lifecycle destroy → removeViewImmediate → cleanup
```

---

### 2.4 Notifications

| Channel | ID | Importance | Behavior | Actions |
|---------|----|------------|----------|---------|
| **Timer** | `channel_vision_timer` | `LOW` (min) | Ongoing while session active (incl. `RestBreak`), `setOngoing(true)`/`setOnlyAlertOnce(true)`, progress bar | Working: Pause or Resume (paused) + Take Break (→ `ACTION_TRIGGER_BREAK`) + Reset + Stop. RestBreak (timer notification): Looked Away (non-strict only, → `ACTION_COMPLETE_BREAK`) + Snooze + Stop (non-strict only). Snoozed: Take Break + Stop. Idle: Start. Content tap → `MainActivity` |
| **Break** | `channel_vision_break_v2` | `HIGH` (max) | Full-screen intent (`BreakActivity`), `setFullScreenIntent()`, `setCategory(CATEGORY_ALARM)`, chronometer | Looked Away (non-strict only, → `ACTION_COMPLETE_BREAK`) + Snooze (→ `ACTION_SNOOZE`); no Start/Dismiss action. Snooze label uses the `snoozeMinutes` pref |

**Break Alert Specifics**

| Property | Value |
|----------|-------|
| `setWhen()` | `System.currentTimeMillis() + breakDuration` (future timestamp) |
| `setUsesChronometer()` | `true` (counts down from `when`) |
| `setShowWhen()` | `true` |
| `setPriority()` | `PRIORITY_MAX` |
| `setVisibility()` | Not set (no `setVisibility` call in `NotificationHelper`) |
| Full-screen Intent | `PendingIntent.getActivity(BreakActivity, FLAG_IMMUTABLE)` created by `AppNavigation.breakPendingIntent()` through `NotificationTargets` |

**State-Driven Actions**

| Timer State | Timer Notification Actions | Break Notification |
|-------------|----------------------------|-------------------|
| `Idle` | Start action only (not ongoing) | Hidden |
| `Working` | Pause (or Resume if paused), Take Break, Reset, Stop | Hidden |
| `RestBreak` | Also posted: I Looked Away / Done for long breaks (non-strict only), Snooze, Stop (non-strict only) | I Looked Away / Done for long breaks (non-strict only), Snooze (posted only when overlay is not showing); long breaks use "Long Break" title and format time as m:ss |
| `Snoozed` | Take Break, Stop | Hidden |

---

### 2.5 Boot & Background

| Component | Specification |
|-----------|---------------|
| **Receiver** | `BootReceiver` extending `BroadcastReceiver` |
| **Intents** | `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED` only (manifest + `BootReceiver` ignores all other actions) |
| **Action** | On both actions: clear the saved session on `domain.session.SessionWriteLane` FIRST, then read prefs; if `prefs.startOnBoot` → `VisionTimerService.start(context)` (`ACTION_START`, fresh). The previous session is NOT restored on either path |
| **Service Action** | `ACTION_START` → the foreground service starts a fresh session (the boot/update path does not restore the previous snapshot) |
| **Restart Policy** | `START_STICKY` service restart; no app-level AlarmManager or WorkManager scheduling; WorkManager is present only transitively via Glance. |
| **Boot Count Use** | Snapshot scoping: the saved `bootCount` (`Settings.Global.BOOT_COUNT`, `-1` if unavailable) must match the current value on load, otherwise the snapshot is discarded |

**Boot Flow**

```
BOOT_COMPLETED → BootReceiver.onReceive()
    → clear saved session on SessionWriteLane
    → read prefs → if startOnBoot: VisionTimerService.start(ACTION_START, fresh)

MY_PACKAGE_REPLACED → BootReceiver.onReceive()
    → clear saved session on SessionWriteLane
    → read prefs → if startOnBoot: VisionTimerService.start(ACTION_START, fresh)
    → previous session is NOT restored
```

---

### 2.6 Battery Optimization

| Attribute | Specification |
|-----------|---------------|
| **Trigger** | Main-screen battery card shown whenever not ignoring battery optimizations; also a battery card in Settings |
| **Check** | `PowerManager.isIgnoringBatteryOptimizations(packageName)` (`PermissionState.kt`) |
| **Request** | `Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)` — opens the system battery-optimization settings list; no package URI and no permission |
| **Auto-Granted** | **No** — user must enable unrestricted battery use in system settings |
| **Rationale UI** | In-app screen explaining: "Allows timer to run reliably in background" with "Open Settings" button |
| **Fallback** | If denied: no fallback scheduling — the foreground-service timer continues; the user can allow unrestricted battery use in Settings |
| **Doze/Standby** | The foreground service keeps the timer running; no exact-alarm wakeups are scheduled |

---

## 3. Permissions Matrix

| Permission | Protection Level | Integration | Requested At | Runtime Grant Required |
|------------|------------------|-------------|--------------|------------------------|
| `BIND_QUICK_SETTINGS_TILE` | Signature (system) | Quick Settings Tile | Manifest | No (system binds) |
| `BIND_APPWIDGET` | Signature (system) | Glance Widget | Manifest | No (system binds) |
| `SYSTEM_ALERT_WINDOW` | Dangerous (special) | Overlay | Runtime (Settings) | Yes |
| `POST_NOTIFICATIONS` | Dangerous | Notifications | Runtime (API 33+) | Yes |
| `RECEIVE_BOOT_COMPLETED` | Normal | Boot Receiver | Manifest | No |
| `FOREGROUND_SERVICE` | Normal | VisionTimerService / TimerSessionController | Manifest | No |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Normal | Timer foreground | Manifest (API 34+) | No |
| `USE_FULL_SCREEN_INTENT` | Normal | Break alert | Manifest | No |
| `VIBRATE` | Normal | Break alert vibration (`AndroidVibrationPlayer` via `VibrationPlayer` port) | Manifest | No |
| `WAKE_LOCK` | Normal | Glance widget updates (transitive via WorkManager) — present in merged manifest; the app does not acquire wake locks directly | Merged manifest (dependency) | No |
| `in.rahulja.vision202020.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Signature (app-internal) | Non-exported dynamic receivers — present in merged manifest | Merged manifest | No |
| `REORDER_TASKS` | Normal | Transitive dependency permission in merged manifest — not declared in the app manifest and not used directly by app code | Merged manifest (dependency) | No |
| — (no permission) | — | Battery settings intent `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` | Runtime (Settings card) | No (opens system settings list) |

---

## 4. Fallback Behaviors

| Integration | Primary | Fallback 1 | Fallback 2 | Degraded UX |
|-------------|---------|------------|------------|-------------|
| Quick Settings | `VisionTileService` | MainActivity (when toggle start is denied) | — | Manual toggle only in app |
| Glance Widget | Glance + StateFlow | Static widget (last known) | Title-row tap → MainActivity (large size only) | No live timer |
| Overlay | SYSTEM_ALERT_WINDOW | Break notification (full-screen intent) | Notification full-screen | Break only via notification |
| Notifications | Channels + actions | Basic notification (no actions) | — (no in-app toast fallback in notification code) | No background alerts |
| Boot / update | BOOT_COMPLETED clears snapshot; `startOnBoot` → fresh `ACTION_START` (`START_STICKY` service restart within the same boot resumes the saved session) | Manual start | — | Timer stops on reboot unless "Start automatically after reboot" is on |
| Battery Opt | Ignore optimizations (settings intent) | Foreground service (no fallback scheduling) | System battery settings | Delayed breaks possible |

---

## 5. API Contracts Reference

All broadcast intents, action strings, and data payloads are defined in **[API_CONTRACTS.md](./API_CONTRACTS.md)**. Key contracts:

| Contract | Defined In |
|----------|------------|
| `ACTION_START`, `ACTION_PAUSE`, `ACTION_RESUME`, `ACTION_SNOOZE`, `ACTION_TRIGGER_BREAK`, `ACTION_COMPLETE_BREAK`, `ACTION_RESET`, `ACTION_STOP`, `ACTION_TOGGLE` (service intent actions; `ACTION_RESTORE` is a no-op on a live service) | API_CONTRACTS.md §1 |
| `TimerStatus` sealed interface (StateFlow) | API_CONTRACTS.md §2 |
| `VisionTimerService` commands (`ACTION_START`, `ACTION_STOP`, `ACTION_RESTORE`) | API_CONTRACTS.md §1 |
| Notification action PendingIntents → service actions (`NotificationActionFactory`, `AppNavigation`/`NotificationTargets`, action constants `domain/port/TimerServiceActions`) | API_CONTRACTS.md §5 |

---

## 6. Testing Checklist

| Surface | Unit Test | Integration Test | Manual Verify |
|---------|-----------|------------------|---------------|
| Quick Settings | `VisionTileService` state mapping (`TileStatusMapper`) | Tile tap → `BreakActionPolicy` / `TimerCommands.toggle()` | Tile reflects app-scoped state |
| Glance Widget | GlanceAppWidget update logic | Widget resize, button clicks | Small/Large render, StateFlow sync |
| Overlay | `OverlayManager`/`OverlayWindowHost` (`OverlayManagerTest`) | Permission grant/deny, config change | Draw over apps, dismiss on break end/snooze |
| Notifications | Channel creation, action intents | Full-screen intent launch | Chronometer countdown, priority |
| Boot | BootReceiver logic | Reboot device, package replace | Fresh start only if `startOnBoot`; previous session is NOT restored |
| Battery Opt | isIgnoring check | Settings dialog flow | Doze mode timer accuracy |

---

*End of Platform Integration Specs*