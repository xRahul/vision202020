# API Contracts

This section defines the public API contracts for the Vision 20-20-20 system. Each contract specifies request/response semantics, error handling, and versioning/compatibility guarantees.

---

## 1. Service Intent Actions

**Component:** `VisionTimerService`  
**Transport:** Android `Intent` with `Action` string + `Bundle` extras  
**Concurrency:** Single-threaded handler (service looper) — serialized execution guaranteed

| Action | Extras | Response Semantics | Error Handling |
|--------|--------|-------------------|----------------|
| `START` | `durationSec: Int` (optional, default 20min) | Async — returns immediately; `StateFlow` emits `Running` within 100ms | Invalid duration → `IllegalArgumentException` logged, uses default |
| `RESTORE` | none | Reconstructs timer from persisted state; emits current `TimerStatus` | Corrupt persistence → resets to `Idle`, logs warning |
| `PAUSE` | none | Idempotent — emits `Paused` if `Running`, no-op otherwise | None |
| `RESUME` | none | Idempotent — emits `Running` if `Paused`, no-op otherwise | None |
| `RESET` | none | Emits `Idle`, cancels all alarms/notifications | None |
| `STOP` | none | Emits `Idle`, stops foreground service, cancels alarms | None |
| `TRIGGER_BREAK` | `totalSec: Int`, `strictMode: Boolean` | Starts break countdown; emits `BreakRunning` | Invalid params → uses defaults (20s, strict=false) |
| `COMPLETE_BREAK` | `fromBreakUi: Boolean` | Ends break; emits `Running` (work) or `Idle` (if cycles done) | None |
| `SNOOZE` | `minutes: Int` (1–60) | Delays break; emits `Snoozed` with `resumeAt` timestamp | Out of range → clamps to 1/60, logs warning |
| `TOGGLE` | none | `Running`↔`Paused`, `Idle`→`START(default)` | None |

**Versioning:** Action strings are stable. New actions append-only. Extras are optional with defaults — forward/backward compatible.

---

## 2. StateFlow Contract

**Component:** `VisionTimerStateHolder`  
**Type:** `StateFlow<TimerStatus>` (read-only, single writer: `VisionTimerService`)  
**Thread-safety:** Safe for multi-subscriber observation (UI, Tile, Widget, Notification)

### TimerStatus (sealed interface)

| State | Fields | Emitted By |
|-------|--------|------------|
| `Idle` | — | `RESET`, `STOP`, cycles complete |
| `Running` | `remainingSec: Int`, `totalSec: Int`, `cycle: Int`, `maxCycles: Int` | `START`, `RESUME`, `COMPLETE_BREAK` |
| `Paused` | `remainingSec: Int`, `totalSec: Int`, `cycle: Int`, `maxCycles: Int` | `PAUSE`, `TOGGLE` from Running |
| `BreakRunning` | `remainingSec: Int`, `totalSec: Int`, `strictMode: Boolean`, `cycle: Int` | `TRIGGER_BREAK` |
| `Snoozed` | `resumeAt: Long` (epoch ms), `cycle: Int` | `SNOOZE` |

**Subscription semantics:**
- `subscriptionCount == 0` → service may stop foreground (after grace period)
- Replay: `1` — new subscribers receive latest state immediately
- No backpressure — UI must handle rapid emissions (tick = 1s)

**Error handling:** StateFlow never errors. Invalid internal state → logs + emits `Idle`.

**Versioning:** `TimerStatus` is sealed — new states are non-breaking additions. Fields append-only with defaults.

---

## 3. Tile Contract

**Component:** `VisionTileService` (extends `TileService`)  
**Lifecycle callbacks:** System-managed

| Callback | Trigger | Contract Action |
|----------|---------|-----------------|
| `onTileAdded()` | User adds tile | Register StateFlow subscription; update tile UI |
| `onTileRemoved()` | User removes tile | Unsubscribe; release resources |
| `onStartListening()` | Tile becomes visible | Subscribe to StateFlow; push current state |
| `onStopListening()` | Tile hidden | Unsubscribe |
| `onClick()` | User taps tile | Dispatch `TOGGLE` intent to service |

**Tile UI State Mapping:**

| TimerStatus | Tile Label | Tile Icon | Tile State |
|-------------|------------|-----------|------------|
| `Idle` | "Start" | Play | `STATE_INACTIVE` |
| `Running` | "Pause" | Pause | `STATE_ACTIVE` |
| `Paused` | "Resume" | Play | `STATE_INACTIVE` |
| `BreakRunning` | "Break" | Coffee | `STATE_ACTIVE` |
| `Snoozed` | "Snoozed" | Snooze | `STATE_INACTIVE` |

**Error handling:** Exceptions in callbacks → log + show "Error" tile state (inactive). Never crash host.

**Versioning:** Tile API is Android platform-defined. Service intent actions (Section 1) are the extension point.

---

## 4. Widget Contract

**Component:** `VisionGlanceWidget` (Glance `AppWidget`)  
**Update trigger:** `StateFlow` subscription + `GlanceAppWidget.update()`

### provideGlance() Contract

```
@Composable
fun provideGlance(state: TimerStatus): GlanceIdling
```

| TimerStatus | Primary Button | Secondary Button | Tap Action (Non-button) |
|-------------|----------------|------------------|-------------------------|
| `Idle` | "Start" → `START` | — | Opens MainActivity |
| `Running` | "Pause" → `PAUSE` | — | Opens MainActivity |
| `Paused` | "Resume" → `RESUME` | — | Opens MainActivity |
| `BreakRunning` (strict=false) | "Skip" → `COMPLETE_BREAK(fromBreakUi=true)` | "Snooze 5m" → `SNOOZE(5)` | Opens BreakActivity |
| `BreakRunning` (strict=true) | — | — | Opens BreakActivity (full-screen) |
| `Snoozed` | "Resume Now" → `RESUME` | — | Opens MainActivity |

**Error handling:** Glance recomposition errors → fallback to "Error" text, log. Widget never crashes launcher.

**Versioning:** Glance layout is versioned via `android:versionCode` in widget info. StateFlow contract (Section 2) drives content — backward compatible.

---

## 5. Notification Contract

**Component:** `VisionTimerService` → `NotificationManager`  
**Foreground service notification + break notification**

### Action Buttons → PendingIntents

| Notification Context | Button Label | Action Intent | Extras |
|----------------------|--------------|---------------|--------|
| Work running | Pause | `PAUSE` | — |
| Work paused | Resume | `RESUME` | — |
| Break (non-strict) | Skip | `COMPLETE_BREAK` | `fromBreakUi=true` |
| Break (non-strict) | Snooze 5m | `SNOOZE` | `minutes=5` |
| Break (strict) | — | — | Tap → `BreakActivity` |
| Any | Stop | `STOP` | — |
| Any | Reset | `RESET` | — |

**PendingIntent flags:** `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`

**Error handling:** PendingIntent send failure → log, notification remains. Service handles duplicate actions idempotently.

**Versioning:** Notification channels stable. Action intents use Section 1 contract — new actions add buttons without breaking existing.

---

## 6. Overlay Contract

**Component:** `OverlayManager` (system alert window)  
**Entry point:** `showBreakOverlay(remainingSec, totalSec, strictMode, snoozeMin, theme, onSkip, onSnooze)`

### Parameters

| Param | Type | Description |
|-------|------|-------------|
| `remainingSec` | `Int` | Countdown seconds (updates via callback) |
| `totalSec` | `Int` | Total break duration (for progress ring) |
| `strictMode` | `Boolean` | If true, hide skip/snooze buttons |
| `snoozeMin` | `Int` | Default snooze minutes (1–60) |
| `theme` | `OverlayTheme` | `Light` / `Dark` / `System` |
| `onSkip` | `() → Unit` | Callback → service `COMPLETE_BREAK(fromBreakUi=true)` |
| `onSnooze` | `(minutes: Int) → Unit` | Callback → service `SNOOZE(minutes)` |

### Lifecycle

| Event | Overlay Action |
|-------|----------------|
| Break starts | `showBreakOverlay(...)` — adds window |
| Tick (1s) | Update `remainingSec` text + progress |
| `onSkip` invoked | Remove window → callback → service |
| `onSnooze` invoked | Remove window → callback → service |
| Break ends naturally | Remove window (no callback) |
| Permission revoked | Log warning, fallback to full-screen `BreakActivity` |

**Error handling:** WindowManager exceptions → log, start `BreakActivity` as fallback. Callbacks wrapped in try-catch.

**Versioning:** Callback interface is SAM — new parameters append with defaults. `OverlayTheme` enum append-only.

---

## 7. BreakActivity Contract

**Component:** `BreakActivity` (full-screen, `Theme.Translucent.NoTitleBar`)  
**Launch:** `Intent` from notification tap (strict break) or overlay skip/snooze fallback

### Intent Extras

| Extra | Type | Default |
|-------|------|---------|
| `totalSec` | `Int` | 20 |
| `strictMode` | `Boolean` | `false` |
| `snoozeMin` | `Int` | 5 |

### UI Contract

| Element | Behavior |
|---------|----------|
| Countdown ring | Updates every second from `remainingSec` |
| Skip button | Visible if `!strictMode` → `finish()` + `COMPLETE_BREAK(fromBreakUi=true)` |
| Snooze button | Visible if `!strictMode` → shows dialog → `SNOOZE(minutes)` + `finish()` |
| Back press | If `strictMode` → no-op (consumed). Else → `COMPLETE_BREAK(fromBreakUi=true)` + `finish()` |
| Activity finish | Always removes overlay if showing |

### Result Codes (setResult)

| Code | Meaning |
|------|---------|
| `RESULT_OK` | Break completed normally |
| `RESULT_CANCELED` | User skipped (non-strict) |
| `RESULT_FIRST_USER + 1` | User snoozed |

**Error handling:** Uncaught exceptions → `finish()` + log. Service receives no callback — timer continues via StateFlow.

**Versioning:** Intent extras optional with defaults. Result codes stable. New extras append-only.

---

## Cross-Cutting Concerns

### Compatibility Matrix

| Contract | Min API | Target API | Deprecation Policy |
|----------|---------|------------|-------------------|
| Service Intents | 24 | 34 | Never remove actions; only add |
| StateFlow | 24 | 34 | Sealed interface — new states OK |
| Tile Service | 24 | 34 | Platform-defined |
| Glance Widget | 24 | 34 | Layout versioned via widget info |
| Notifications | 24 | 34 | Channel stable; actions via intents |
| Overlay Manager | 24 | 34 | Permission gated; fallback to Activity |
| BreakActivity | 24 | 34 | Intent extras append-only |

### Error Propagation

- **Service layer:** Never throws — logs + emits safe state (`Idle`)
- **UI layer (Tile/Widget/Overlay/Activity):** Catch all → log + fallback UI
- **System callbacks:** Never crash host process

### Observability

All contract entry/exit points emit structured logs:
```
[Contract] Action=START durationSec=1200 correlationId=abc123
[Contract] StateFlow.emit Running(remainingSec=1200, cycle=1)
[Contract] Tile.onClick → TOGGLE
[Contract] Widget.provideGlance Running→Pause button
[Contract] Notification.action PAUSE
[Contract] Overlay.showBreakOverlay strictMode=false
[Contract] BreakActivity.finish result=OK
```

Correlation ID flows across contracts for end-to-end tracing.