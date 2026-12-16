# API Contracts

This section defines the public API contracts for the Vision 20-20-20 system. Each contract specifies request/response semantics, error handling, and versioning/compatibility guarantees.

---

## 1. Service Intent Actions

**Component:** `VisionTimerService`  
**Transport:** Android `Intent` with `Action` string + `Bundle` extras  
**Concurrency:** Single-threaded handler (service looper) — serialized execution guaranteed

| Action | Extras | Response Semantics | Error Handling |
|--------|--------|-------------------|----------------|
| `START` | none (duration comes from prefs `workDurationMinutes`) | Async — returns immediately; `StateFlow` emits fresh `Working` | None (prefs clamped at read/write) |
| `RESTORE` | none | No-op on a live service (restore runs in controller start via `SessionRestorer`) | No/invalid snapshot → service `stopSelf()`s; never reconstructs or starts fresh here |
| `PAUSE` | none | Idempotent — emits `Working` with `pauseReason=MANUAL` if running and not paused, no-op otherwise | None |
| `RESUME` | none | Idempotent — emits running `Working` if paused, no-op otherwise | None |
| `RESET` | none | If a session is active, `engine.reset()` emits fresh `Working` (not `Idle`); no-op if no session | None |
| `STOP` | none | Emits `Idle`, stops foreground service | None |
| `TRIGGER_BREAK` | none (duration/strict from prefs) | Starts break countdown; emits `RestBreak` | None |
| `COMPLETE_BREAK` | `fromBreakUi: Boolean` (the only extra) | Ends break; emits fresh `Working`. In strict mode a non-`fromBreakUi` request is gated (break alert reposted) | None |
| `SNOOZE` | none (minutes from pref `snoozeMinutes`, range 1–10, default 5) | Delays break; emits `Snoozed` with `remainingSeconds = totalSeconds = snoozeMinutes * 60` and an elapsedRealtime `deadlineTimestampMs` | None (no clamping of an extra; pref clamped) |
| `TOGGLE` | none | Resolved against the restored state after restore (tile/widget entry point) | None |

**Versioning:** Action strings are stable. New actions append-only. `START`/`SNOOZE`/`TRIGGER_BREAK` take no duration extras (prefs-driven); the only action extra in use is `COMPLETE_BREAK`'s `fromBreakUi`.

---

## 2. StateFlow Contract

**Component:** `TimerStateStore` (`domain/timer/TimerStateStore.kt` + `TimerStateStoreImpl`), app-scoped in `AppContainer`
**Type:** `StateFlow<TimerStatus>` (read-only, single writer: `TimerSessionController` via `TimerStateMutator`)

**Thread-safety:** Safe for multi-subscriber observation (UI, Tile, Widget, Notification)

### TimerStatus (sealed interface)

| State | Fields | Emitted By |
|-------|--------|------------|
| `Idle` | — | Initial state, `STOP` |
| `Working` | `remainingSeconds: Int`, `elapsedSeconds: Int`, `totalSeconds: Int`, `pauseReason: PauseReason`, `deadlineTimestampMs: Long` (elapsedRealtime), `remainingAtPauseMs: Long` (paused iff `pauseReason != NONE` — there is no separate `Paused` state) | `START`, `RESUME`, `COMPLETE_BREAK`, `RESET` |
| `RestBreak` | `remainingSeconds: Int`, `totalSeconds: Int`, `breakStartedTimestampMs: Long` (elapsedRealtime), `kind: BreakKind`, `ideaId: BreakIdeaId?` | `TRIGGER_BREAK`, tick/deadline expiry, `Snoozed` expiry |
| `Snoozed` | `remainingSeconds: Int`, `totalSeconds: Int`, `deadlineTimestampMs: Long` (elapsedRealtime), `kind: BreakKind` | `SNOOZE` |

**Subscription semantics:**
- No subscription-count lifecycle exists (zero `subscriptionCount` in src): the service never stops because observers reach zero. It stops only on restore failure (no resumable snapshot and no pending command → `stopSelf()`), explicit `STOP`, or timer-stop teardown
- Replay: `1` — new subscribers receive latest state immediately
- No backpressure — UI must handle rapid emissions (tick = 1s)

**Error handling:** StateFlow never errors.

**Versioning:** `TimerStatus` is sealed — new states are non-breaking additions. Fields append-only with defaults.

---

## 3. Tile Contract

**Component:** `VisionTileService` (extends `TileService`)  
**Lifecycle callbacks:** System-managed

| Callback | Trigger | Contract Action |
|----------|---------|-----------------|
| `onTileAdded()` | User adds tile | No override in code (platform default; subscription happens in `onStartListening()` only) |
| `onTileRemoved()` | User removes tile | No override in code (platform default) |
| `onStartListening()` | Tile becomes visible | Subscribe to StateFlow; push current state |
| `onStopListening()` | Tile hidden | Unsubscribe |
| `onClick()` | User taps tile | `BreakActionPolicy.tapAction()`: strict break opens break screen, otherwise dispatch `TOGGLE` intent to service |

**Tile UI State Mapping:**

| TimerStatus | Tile Label | Tile Icon | Tile State |
|-------------|------------|-----------|------------|
| `Idle` | Tap to start | `ic_stat_vision` (single icon for all states) | `STATE_INACTIVE` |
| `Working` (running) | Time left | `ic_stat_vision` | `STATE_ACTIVE` |
| `Working` (paused) | Paused + time left | `ic_stat_vision` | `STATE_INACTIVE` |
| `RestBreak` | Rest + remaining | `ic_stat_vision` | `STATE_ACTIVE` |
| `Snoozed` | Snoozed + time left | `ic_stat_vision` | `STATE_ACTIVE` |

**Error handling:** There is no "Error" tile state (tile mapping has only `STATE_ACTIVE`/`STATE_INACTIVE`). A prefs-read failure in the strict-mode collector fails closed (`strictMode = true`).

**Versioning:** Tile API is Android platform-defined. Service intent actions (Section 1) are the extension point.

---

## 4. Widget Contract

**Component:** `VisionGlanceWidget` (Glance `AppWidget`)  
**Update trigger:** The service calls `VisionGlanceWidget().updateAll(context)` on state change (5 s throttle, `WIDGET_UPDATE_INTERVAL_MS`); each update runs `provideGlance(context, id)`, which samples `AppContainer.timerStateStore.state` every 5 s and re-reads prefs (500 ms timeout, strict-safe fallback). Labels come from `TimerPresentation` and tap policy from `BreakActionPolicy`.

### provideGlance() Contract

Actual entry point: `override suspend fun provideGlance(context: Context, id: GlanceId)` (not a `@Composable fun provideGlance(state): GlanceIdling` taking state as a parameter). It reads prefs with a 500 ms timeout (strict-safe fallback on timeout/failure), samples `AppContainer.timerStateStore.state` at the 5 s update interval, then `provideContent { … }` composes title/status/button.

| TimerStatus | Primary Button | Secondary Button | Tap Action (Non-button) |
|-------------|----------------|------------------|-------------------------|
| `Idle` | One button → `WidgetToggleActionCallback` → `VisionTimerService.toggle()` | — | Title row only (large size, when shown) → `MainActivity` |
| `Working` | One button → toggle callback (pause/resume label) | — | Title row only → `MainActivity` |
| `RestBreak` (strict=false) | One button → toggle callback (service completes the break) | — | Title row only → `MainActivity` |
| `RestBreak` (strict=true) | One button → `actionStartActivity(container.appNavigation.breakIntent())` (opens break screen; must not skip) | — | Title row only → `MainActivity` |
| `Snoozed` | One button → toggle callback | — | Title row only → `MainActivity` |

**Error handling:** There is no recomposition "Error" text fallback in code. Prefs-read failures fall back to strict-default prefs (timeout + catch-emit); widget toggle denial shows a Toast (`notifyToggleDenied`).

**Versioning:** `vision_widget_info.xml` has no `android:versionCode` attribute (it declares min/target sizes and `updatePeriodMillis=0`); content is driven by the sampled `timerStatus`/prefs in `provideGlance` — backward compatible.

---

## 5. Notification Contract

**Component:** `VisionTimerService` → `NotificationManager`  
**Foreground service notification + break notification**

### Action Buttons → PendingIntents

| Notification Context | Button Label | Action Intent | Extras |
|----------------------|--------------|---------------|--------|
| Working (running) | Pause | `PAUSE` | — |
| Working (paused) | Resume | `RESUME` | — |
| Working | Take Break | `TRIGGER_BREAK` | — |
| Working | Reset | `RESET` | — |
| Working | Stop | `STOP` | — |
| RestBreak (timer + break alert, non-strict only) | Looked Away | `COMPLETE_BREAK` | `fromBreakUi=false` (notification path; strict-gated) |
| RestBreak (timer + break alert) | Snooze (`snoozeMinutes` pref, default 5m) | `SNOOZE` | — (no minutes extra) |
| RestBreak (timer notification only, non-strict) | Stop | `STOP` | — |
| RestBreak (strict) | Snooze only on the break alert; skip needs the hold on the break screen | `SNOOZE` | Tap break alert → `BreakActivity` (full-screen intent) |
| Snoozed (timer notification) | Take Break, Stop | `TRIGGER_BREAK`, `STOP` | — |
| Idle (timer notification) | Start | `START` | — |

**PendingIntent flags:** `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`

**Error handling:** PendingIntent send failure → log, notification remains. Service handles duplicate actions idempotently.

**Versioning:** Notification channels stable. Action intents use Section 1 contract — new actions add buttons without breaking existing.

---

## 6. Overlay Contract

**Component:** `BreakOverlay` port implemented by `OverlayManager` (`OverlayStatusAdapter` + `OverlayWindowHost`)
**Entry point:** `showBreakOverlay(presentation: OverlayPresentation, onSkip: () -> Unit, onSnooze: () -> Unit)`

### Presentation fields (`OverlayPresentation`)

| Field | Type | Description |
|-------|------|-------------|
| `remainingSeconds` | `Int` | Countdown seconds (updates via `updateCountdown`) |
| `totalSeconds` | `Int` | Total break duration (for progress ring) |
| `strictMode` | `Boolean` | If true, skip requires a 2 s hold; snooze is unconditional including strict mode |
| `snoozeMinutes` | `Int` | Snooze minutes from pref (1–10, default 5) |
| `appTheme` | `AppThemeMode` | `LIGHT` / `DARK` / `OLED_BLACK` |
| `kind` | `BreakKind` | `SHORT`/`LONG`; selects long break heading, fallback copy, and `MM:SS` countdown |
| `ideaId` | `BreakIdeaId?` | Stable typed catalog ID resolved to localized copy; null/unknown uses fallback |
| `showSuggestion` | `Boolean` | Hides suggestion text when Break Suggestions is off |

| Callback | Description |
|----------|-------------|
| `onSkip` | Dismisses overlay then invokes controller `completeBreakFromUiForDelivery()` (via `completeBreakGated(fromBreakUi=true)`) |
| `onSnooze` | Dismisses overlay then invokes engine snooze using the `snoozeMinutes` pref (no minutes argument) |

### Lifecycle

| Event | Overlay Action |
|-------|----------------|
| Break starts | `showBreakOverlay(...)` — adds window |
| Tick (1s) | Update `remainingSec` text + progress |
| `onSkip` invoked | Remove window → callback → service |
| `onSnooze` invoked | Remove window → callback → service |
| Break ends naturally | Remove window (no callback) |
| Permission revoked / keyguard locked | Overlay not shown; service falls back to the break notification (full-screen intent) |

**Error handling:** No overlay permission → `showBreakOverlay()` returns silently and the break notification is used instead. `onSkip`/`onSnooze` are direct dismiss+callback wrappers (not try-catch wrapped); the try blocks in `OverlayManager` cover `addView`/config-change `updateViewLayout` only.

**Versioning:** Callback interface is SAM — new parameters append with defaults. `AppThemeMode` (`LIGHT`/`DARK`/`OLED_BLACK`) is the theme type.

---

## 7. BreakActivity Contract

**Component:** `BreakActivity` (full-screen; `setShowWhenLocked` + `setTurnScreenOn` + `FLAG_KEEP_SCREEN_ON`)
**Launch:** `Intent` from notification tap (strict break) or overlay skip/snooze fallback

### Intent Extras

None. `BreakViewModel` reads timer status from `AppContainer.timerStateStore` and fail-closed prefs from `PreferencesRepository` (`strictMode`, `snoozeMinutes`, `restDurationSeconds`, `longBreaksEnabled`, `longBreakDurationMinutes`, `breakSuggestionsEnabled`); until prefs load it uses strict-safe defaults (`STRICT_SAFE_PREFERENCES`) and `BreakActionPolicy.canSkipFromBreakScreen()` ignores skips. The ViewModel also owns the 2 s cold-start guard and dispatches complete/snooze through `TimerCommands`.

### UI Contract

| Element | Behavior |
|---------|----------|
| Countdown ring | Updates every second from `remainingSec` |
| Skip button | Always visible, but behaviour depends on mode: non-strict → plain tap → `finish()` + `COMPLETE_BREAK(fromBreakUi=true)`; strict → 2 s hold-to-skip (TalkBack: confirm dialog) |
| Snooze button | Always visible (strict included) → service snooze with the `snoozeMinutes` pref + `finish()` (no dialog) |
| Back press | Always swallowed (both modes); skipping requires the visible Skip/hold control |
| Activity finish | Finishes when `BreakViewModel.shouldFinish` emits (skip/snooze, break left, or cold-start guard); the overlay is dismissed by the service on state change, not by this activity |

### Result Codes (setResult)

None — `BreakActivity` never calls `setResult`; outcomes go through service actions (`COMPLETE_BREAK` / `SNOOZE`).

**Error handling:** There is no uncaught-exception → `finish()` handler. A prefs-flow failure falls back to strict-safe defaults (`UserPreferences(strictMode = true)`); the cold-start guard finishes only when no `RestBreak` is observed within 2 s. Service completion goes through actions, not activity results.

**Versioning:** No intent extras and no result codes (see above); new service actions append-only.

---

## Cross-Cutting Concerns

### Compatibility Matrix

| Contract | Min API | Target API | Deprecation Policy |
|----------|---------|------------|-------------------|
| Service Intents | 26 | 36 | Never remove actions; only add |
| StateFlow | 26 | 36 | Sealed interface — new states OK |
| Tile Service | 26 | 36 | Platform-defined |
| Glance Widget | 26 | 36 | Layout versioned via widget info |
| Notifications | 26 | 36 | Channel stable; actions via intents |
| Overlay Manager | 26 | 36 | Permission gated; fallback to break notification |
| BreakActivity | 26 | 36 | No extras/result codes; state + prefs read from AppContainer/DataStore via BreakViewModel |

### Error Propagation

- **Service layer:** Handler failures are caught (`runCatchingCancellable`) and logged under component tags; the service does not emit a synthetic `Idle` on handler errors
- **UI surfaces:** Each surface has its own fail-safe, not a shared catch-all: tile/widget prefs failures fail closed to strict defaults, overlay falls back to the break notification, `BreakActivity` falls back to strict-safe prefs

### Observability

Components log failures with Android `Log` under component tags (e.g. tile/widget prefs-read failures fail closed to strict defaults). There are no `[Contract]` structured logs and no correlation IDs anywhere in code (grep-verified: zero `[Contract]` / `correlationId` strings in `app/src/main`).