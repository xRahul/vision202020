# Platform Integration Specs

> **Status**: Draft  
> **Owner**: Vision 20-20-20 Team  
> **Last Updated**: 2026-12-04  
> **Related**: [API_CONTRACTS.md](./API_CONTRACTS.md)

---

## 1. Integration Inventory

| # | Surface | Type | Entry Point | Key Permission | Fallback |
|---|---------|------|-------------|----------------|----------|
| 1 | Quick Settings Tile | System UI | `TileService` | `BIND_QUICK_SETTINGS_TILE` | App shortcut |
| 2 | Glance Widget | AppWidget | `GlanceAppWidgetReceiver` | `BIND_APPWIDGET` | MainActivity |
| 3 | Overlay | SYSTEM_ALERT_WINDOW | `OverlayService` | `SYSTEM_ALERT_WINDOW` | Full-screen Activity |
| 4 | Notifications | NotificationManager | `NotificationService` | `POST_NOTIFICATIONS` | In-app toast/snackbar |
| 5 | Boot & Background | BroadcastReceiver + Service | `BootReceiver` → `VisionTimerService` | `RECEIVE_BOOT_COMPLETED` | Manual start |
| 6 | Battery Optimization | Settings Intent | `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | User-initiated |

---

## 2. Spec per Surface

### 2.1 Quick Settings Tile

| Attribute | Specification |
|-----------|---------------|
| **Service Class** | `QuickSettingsTileService` extending `TileService` |
| **Icon** | `ic_tile_active` (ACTIVE) / `ic_tile_inactive` (INACTIVE) — vector, 24×24 dp, tintable |
| **Label** | "Vision 20-20-20" (string resource `tile_label`) |
| **States** | `STATE_ACTIVE` (timer running), `STATE_INACTIVE` (idle), `STATE_UNAVAILABLE` (permission denied) |
| **Tap Action** | Broadcast `ACTION_TOGGLE_TIMER` via `TileService#onClick()` |
| **Long Press** | Launch `MainActivity` via `TileService#onStartListening()` pending intent |
| **Update Frequency** | Push on state change via `Tile#updateTile()`; periodic refresh every 15 min via `AlarmManager` (inexact) |
| **State Source** | `VisionTimerService` StateFlow `timerState` → `TileService` observes via `LocalBroadcastManager` |

**State Transition Diagram**

```
INACTIVE ──tap──▶ ACTIVE ──tap──▶ INACTIVE
  ▲                                    │
  └────── long press ──────────────────┘ (opens app)
```

---

### 2.2 Glance Widget

| Attribute | Specification |
|-----------|---------------|
| **Receiver** | `VisionGlanceWidgetReceiver` extending `GlanceAppWidgetReceiver` |
| **Sizes** | `Small` (2×2 cells), `Large` (4×2 cells) |
| **Small Layout** | Circular progress (timer), label "Next break in", time remaining, primary button "Start" |
| **Large Layout** | Small layout + session count, streak, secondary button "Skip" |
| **State Source** | `VisionTimerService.timerState` (StateFlow) → `GlanceAppWidget.update()` via `glanceWidgetUpdate()` coroutine |
| **Button Logic** | `if (strictMode && isBreakDue) → startActivity(BreakActivity) else → sendBroadcast(ACTION_TOGGLE_TIMER)` |
| **Update Throttling** | Debounce 500 ms; max 1 update/30 s; batch via `WorkManager` periodic (15 min) for non-critical refresh |
| **Deep Link** | Tap widget body → `MainActivity`; buttons → broadcast intents |

**Size Variants**

| Size | Cells | Max Content | Min API |
|------|-------|-------------|---------|
| Small | 2×2 | Timer + 1 button | 23 |
| Large | 4×2 | Timer + stats + 2 buttons | 24 |

---

### 2.3 Overlay (SYSTEM_ALERT_WINDOW)

| Attribute | Specification |
|-----------|---------------|
| **Service** | `OverlayService` extending `Service` |
| **Window Type** | `TYPE_APPLICATION_OVERLAY` (API 26+) / `TYPE_PHONE` (fallback) |
| **Flags** | `FLAG_NOT_FOCUSABLE \| FLAG_NOT_TOUCH_MODAL \| FLAG_LAYOUT_IN_SCREEN \| FLAG_WATCH_OUTSIDE_TOUCH` |
| **Layout** | `ComposeView` with `CompositionLocalProvider(LocalLifecycleOwner provides serviceLifecycleOwner)` |
| **LifecycleOwner** | Custom `ServiceLifecycleOwner` implementing `LifecycleOwner`, `ViewModelStoreOwner`, `SavedStateRegistryOwner` |
| **Config Changes** | `onConfigurationChanged()` → recompose via `ComposeView.recompose()`; handle density/font scale |
| **Permission Gate** | `Settings.canDrawOverlays(this)` checked in `onCreate()`; if false → stopSelf(), show rationale dialog via `MainActivity` |
| **Dismiss** | Swipe down gesture (handled in Compose), or `ACTION_DISMISS_OVERLAY` broadcast |
| **Z-Order** | Below keyguard, above apps; respects `SYSTEM_ALERT_WINDOW` ranking |

**Overlay Lifecycle**

```
onCreate → check permission → inflate ComposeView → addView(WindowManager)
         ↓
onConfigurationChanged → recompose
         ↓
onDestroy → removeView → cleanup ViewModelStore
```

---

### 2.4 Notifications

| Channel | ID | Importance | Behavior | Actions |
|---------|----|------------|----------|---------|
| **Timer** | `channel_timer` | `LOW` (min) | Ongoing, `setOngoing(true)`, `setOnlyAlertOnce(true)`, progress bar | Pause (→ `ACTION_PAUSE`), Skip (→ `ACTION_SKIP`), Open App |
| **Break** | `channel_break` | `HIGH` (max) | Full-screen intent (`BreakActivity`), `setFullScreenIntent()`, `setCategory(CATEGORY_ALARM)`, chronometer | Start Break (→ `BreakActivity`), Snooze 5m (→ `ACTION_SNOOZE`), Dismiss |

**Break Alert Specifics**

| Property | Value |
|----------|-------|
| `setWhen()` | `System.currentTimeMillis() + breakDuration` (future timestamp) |
| `setUsesChronometer()` | `true` (counts down from `when`) |
| `setShowWhen()` | `false` (chronometer replaces timestamp) |
| `setPriority()` | `PRIORITY_MAX` |
| `setVisibility()` | `VISIBILITY_PUBLIC` |
| Full-screen Intent | `PendingIntent.getActivity(BreakActivity, FLAG_IMMUTABLE)` |

**State-Driven Actions**

| Timer State | Timer Notification Actions | Break Notification |
|-------------|----------------------------|-------------------|
| `IDLE` | Hidden | Hidden |
| `RUNNING` | Pause, Skip | Hidden |
| `BREAK_DUE` | Hidden | Start Break, Snooze, Dismiss |
| `BREAK_ACTIVE` | Hidden | Dismiss (auto-clears on break end) |

---

### 2.5 Boot & Background

| Component | Specification |
|-----------|---------------|
| **Receiver** | `BootReceiver` extending `BroadcastReceiver` |
| **Intents** | `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `QUICKBOOT_POWERON` (OEM) |
| **Action** | `bootCount++` (SharedPreferences); if `prefs.startOnBoot` → `startForegroundService(VisionTimerService.ACTION_RESTORE)` |
| **Service Action** | `ACTION_RESTORE` → `VisionTimerService` reads persisted `TimerState` → resumes countdown if was running |
| **Restart Policy** | `START_STICKY` (service); `WorkManager` backup schedule (15 min) for Doze |
| **Boot Count Use** | Analytics (local only); threshold for "first run after update" UI |

**Boot Flow**

```
BOOT_COMPLETED → BootReceiver.onReceive()
    → increment bootCount
    → if startOnBoot: Context.startForegroundService(Intent(ACTION_RESTORE))
    → VisionTimerService.onStartCommand(ACTION_RESTORE)
        → restore TimerState from DataStore
        → if wasRunning: resume countdown, post notifications
```

---

### 2.6 Battery Optimization

| Attribute | Specification |
|-----------|---------------|
| **Trigger** | First run, or after `MY_PACKAGE_REPLACED`, or user opens Settings screen |
| **Check** | `PowerManager.isIgnoringBatteryOptimizations(packageName)` |
| **Request** | `Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))` |
| **Auto-Granted** | **No** — user must approve in system dialog |
| **Rationale UI** | In-app screen explaining: "Allows timer to run reliably in background" with "Open Settings" button |
| **Fallback** | If denied: `WorkManager` periodic (15 min) + `AlarmManager` inexact (30 min) to wake service |
| **Doze/Standby** | `setAndAllowWhileIdle()` for critical break alarms; `setExactAndAllowWhileIdle()` for break start |

---

## 3. Permissions Matrix

| Permission | Protection Level | Integration | Requested At | Runtime Grant Required |
|------------|------------------|-------------|--------------|------------------------|
| `BIND_QUICK_SETTINGS_TILE` | Signature (system) | Quick Settings Tile | Manifest | No (system binds) |
| `BIND_APPWIDGET` | Signature (system) | Glance Widget | Manifest | No (system binds) |
| `SYSTEM_ALERT_WINDOW` | Dangerous (special) | Overlay | Runtime (Settings) | Yes |
| `POST_NOTIFICATIONS` | Dangerous | Notifications | Runtime (API 33+) | Yes |
| `RECEIVE_BOOT_COMPLETED` | Normal | Boot Receiver | Manifest | No |
| `FOREGROUND_SERVICE` | Normal | VisionTimerService | Manifest | No |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Normal | Timer foreground | Manifest (API 34+) | No |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Normal (special) | Battery Opt | Runtime (Settings) | Yes |
| `SCHEDULE_EXACT_ALARM` | Dangerous | Break alarms | Runtime (API 31+) | Yes |
| `USE_EXACT_ALARM` | Normal | Break alarms | Manifest (API 33+) | No |

---

## 4. Fallback Behaviors

| Integration | Primary | Fallback 1 | Fallback 2 | Degraded UX |
|-------------|---------|------------|------------|-------------|
| Quick Settings | TileService | App shortcut (long press launcher) | MainActivity | Manual toggle only |
| Glance Widget | Glance + StateFlow | Static widget (last known) | App shortcut | No live timer |
| Overlay | SYSTEM_ALERT_WINDOW | Full-screen Activity (break) | Notification full-screen | Break only via notification |
| Notifications | Channels + actions | Basic notification (no actions) | In-app toast | No background alerts |
| Boot Restore | BOOT_COMPLETED + Service | WorkManager periodic | Manual start | Timer stops on reboot |
| Battery Opt | Ignore optimizations | WorkManager + AlarmManager | User manual wake | Delayed breaks possible |

---

## 5. API Contracts Reference

All broadcast intents, action strings, and data payloads are defined in **[API_CONTRACTS.md](./API_CONTRACTS.md)**. Key contracts:

| Contract | Defined In |
|----------|------------|
| `ACTION_TOGGLE_TIMER`, `ACTION_PAUSE`, `ACTION_SKIP`, `ACTION_SNOOZE`, `ACTION_DISMISS_OVERLAY` | API_CONTRACTS.md §3.1 |
| `TimerState` data class (StateFlow) | API_CONTRACTS.md §2.2 |
| `VisionTimerService` commands (`ACTION_RESTORE`, `ACTION_START`, `ACTION_STOP`) | API_CONTRACTS.md §3.2 |
| Notification action extras (`EXTRA_TIMER_ID`, `EXTRA_BREAK_TYPE`) | API_CONTRACTS.md §4.1 |

---

## 6. Testing Checklist

| Surface | Unit Test | Integration Test | Manual Verify |
|---------|-----------|------------------|---------------|
| Quick Settings | TileService state machine | Tile tap/long press → broadcast | Tile reflects service state |
| Glance Widget | GlanceAppWidget update logic | Widget resize, button clicks | Small/Large render, StateFlow sync |
| Overlay | ServiceLifecycleOwner | Permission grant/deny, config change | Draw over apps, dismiss gesture |
| Notifications | Channel creation, action intents | Full-screen intent launch | Chronometer countdown, priority |
| Boot | BootReceiver logic | Reboot device, package replace | Service restores running timer |
| Battery Opt | isIgnoring check | Settings dialog flow | Doze mode timer accuracy |

---

*End of Platform Integration Specs*