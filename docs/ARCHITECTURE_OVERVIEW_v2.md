# Architecture Overview
## Overview
Vision 20-20-20 is an Android foreground-service–driven timer that supports the 20-20-20 rest pattern (every 20 minutes of screen work, look 20 feet away for 20 seconds), with optional rotating suggestions and opt-in long breaks (off by default). The system centers on a **deadline-based state machine** (`VisionTimerEngine`, using `android.os.SystemClock` via an injectable `timeProvider`) that owns all timer logic, a **`StateFlow` store** (`TimerStateStore`/`TimerStateStoreImpl`, exposed via the `VisionTimerService` companion) that bridges the foreground service to UI, tile, widget, and overlay, and a **foreground service** (`VisionTimerService`) that manages lifecycle, notifications, screen-state receiver, overlay break blocker, and external entry points.
**Core invariant**: The foreground service is the single source of truth for timer state. All other components (Activity, Quick Settings tile, Glance widget, SYSTEM_ALERT_WINDOW overlay) are passive observers or action dispatchers — they never mutate timer state directly.
---
## System Context Diagram
**External touchpoints**
- **User**: Main app (settings, manual start/stop), QS tile (toggle, state glance), Glance widget (toggle, state glance), Break overlay (hold-to-skip, snooze), Notification actions (pause/resume, take break, snooze, stop)
- **OS**: `BOOT_COMPLETED` → `BootReceiver` → restores session; `SCREEN_ON/OFF` → `ScreenStateReceiver` → pauses/resumes work timer; Foreground-service start restrictions (API 31+) → fallback to MainActivity
- **Time**: `SystemClock.elapsedRealtime()` (monotonic) is the **only** clock used for deadlines — immune to wall-clock changes, NTP, timezone, or user time edits.
---
## Component Diagram & Responsibilities
**Key data flow (write path)**
```
User Action (UI/Tile/Widget/Notification/Overlay)
        │
        ▼
VisionTimerService.handleIntent(ACTION_*)
        │
        ▼
VisionTimerEngine.nextStatus(currentStatus, prefs, nowMs)
        │
        ▼
TimerStateStore.updateStatus(newStatus)  (via VisionTimerService)
        │
        ├─► SessionStore.save(snapshot)        (persist)
        ├─► NotificationHelper.update()         (notify)
        ├─► VisionGlanceWidget.updateAll()      (widget, throttled)
        └─► OverlayManager.updateCountdown()    (overlay, if showing)
```
---
## Concurrency & Threading Model
| Component | Thread | Notes |
|-----------|--------|-------|
| `VisionTimerEngine` | Caller's thread (pure function) | No internal state; no synchronization needed |
| `TimerStateStore` | Main (StateFlow) | Single writer (service), many readers (UI/tile/widget/overlay) |
| `VisionTimerService` | Main (service lifecycle) | All handlers run on main; `Handler(Looper.getMainLooper())` for delayed work |
| `ScreenStateReceiver` | Main (broadcast) | Posts to service handler |
| `SessionStore` / `PreferencesRepository` | IO dispatcher (DataStore) | Suspend functions; callers use `withContext(Dispatchers.IO)` |
| `OverlayManager` | Main (window manager) | Must run on UI thread for `WindowManager` calls |
| `BootReceiver` | Main (broadcast) | Starts service; minimal work |
---
## API Design Principles
- **Single writer**: Only `VisionTimerService` mutates state, via `TimerStateStore`'s mutator (`updateStatus`).
- **Passive observers**: UI, tile, widget, overlay subscribe to `StateFlow<TimerStatus>` — never call setters.
- **Pure engine**: `VisionTimerEngine.nextStatus(inputs)` is a deterministic function; all side effects (persistence, notifications, overlay) happen *after* the state transition in the service.
- **Intent-based actions**: External callers (tile, widget, notification, overlay, app) send intents to the service (`ACTION_START`, `ACTION_PAUSE`, etc.) — no direct method calls across process boundaries.
- **Boot-count isolation**: Session persistence is tagged with `bootCount`; on boot mismatch the snapshot is discarded, avoiding stale timers after reboot.
---
## APIs (Design-Relevant Sketches)

### VisionTimerEngine — Pure State Machine
**Signature**: `fun nextStatus(inputs: EngineInputs): TimerStatus`
- **Inputs**: current `TimerStatus`, `UserPreferences`, `nowMs` (monotonic elapsed ms)
- **Output**: next `TimerStatus` (sealed: `Idle`, `Working`, `RestBreak` with `isLongBreak`/`ideaId`, `Snoozed` with `isLongBreak`)
- **No side effects**, no internal state — same inputs always yield same output
- **Transitions** driven by: `START`, `TICK`, `SCREEN_OFF/ON`, `PAUSE/RESUME`, `TRIGGER_BREAK`, `COMPLETE_BREAK`, `SNOOZE`
- **Deadline-based**: all states carry `deadlineMs`; `remaining = max(0, deadline - now)`

### VisionTimerService — External Entry Points
**Exposed**: `StateFlow<TimerStatus>` (read-only) + intent actions
- **Actions** (all `ACTION_*` intents): `START`, `RESTORE`, `PAUSE`, `RESUME`, `RESET`, `STOP`, `TRIGGER_BREAK`, `COMPLETE_BREAK`, `SNOOZE`, `TOGGLE` (QS tile/widget)
- **Returns**: `Boolean` — `false` if foreground-service start denied by OS
- **Internal**: on each action → `engine.nextStatus()` → `stateHolder.setState()` → persist → notify → update widget/overlay

### PreferencesRepository — User Settings
- **Flow**: `preferencesFlow: Flow<UserPreferences>` — single source, reactive
- **Mutations**: typed suspend setters per field (`updateWorkDuration`, `updateRestDuration`, `updateEnforcementMode`, `updateStrictMode`, `updateSoundEnabled`, `updateVibrationEnabled`, `updateAppTheme`, `updateStartOnBoot`, `updateNaturalBreakMinutes`, `updateSnoozeMinutes`)
- **Validation**: bounds enforced in setters (e.g., work 1–120 min, rest 10–300 sec)
- **Storage**: DataStore (`vision_preferences.xml`), survives backup/restore

### SessionStore — Per-Boot Persistence
- **Snapshot**: `SessionSnapshot(status, isSessionActive, bootCount, screenOffAtMs, shortBreaksSinceLongBreak, lastShortIdeaId, lastLongIdeaId)` — codec v3
- **Load**: `load(currentBootCount, nowMs)` → returns snapshot **only if** `bootCount` matches **and** clock-restart checks pass
- **Save**: `save(snapshot)` — called on every state change
- **Clear**: `clear()` — on `STOP` or boot mismatch
- **Storage**: DataStore (`vision_session.xml`), cleared on boot change

### OverlayManager — Break Blocker
- **Gate**: `canDrawOverlays()` — checks `SYSTEM_ALERT_WINDOW` permission
- **Show**: `showBreakOverlay(remainingSec, totalSec, strictMode, snoozeMin, theme, onSkip, onSnooze)`
- **Update**: `updateCountdown(remainingSec)` — called each tick while overlay visible
- **Dismiss**: `dismissOverlay()` — on break complete, snooze, or permission revoked
- **Lifecycle**: created/destroyed with service; runs on main thread (WindowManager)

---
## Data Storage Overview
| Store | File | Scope | Contents | Retention |
|-------|------|-------|----------|-----------|
| **Preferences** | `vision_preferences` (DataStore, no `.xml` suffix, no SharedPreferences) | App-wide, survives backup/restore | All user settings (durations, modes, theme, sound, start-on-boot) | Indefinite |
| **Session** | `vision_session` (DataStore, no `.xml` suffix) | Per-boot | `SessionSnapshot` v3: status, type/idea IDs, long-break counter, bootCount, screenOffAtMs | Cleared on boot change, package replace, or clock restart |
| **Boot Count** | `Settings.Global.BOOT_COUNT` read live via `BootCount.kt` (`-1` if unavailable); not persisted by the app and not written at `BOOT_COMPLETED` | Per-boot | System boot counter scoping the saved snapshot | System-managed |

**Clock-restart detection** (SessionStore.load, exact bounds, no grace):
- Current bootCount `-1` (unavailable) → `null` unconditionally: nothing ever restores, no heuristic fallback
- If `snapshot.bootCount != currentBootCount` → discard (different boot; a saved `-1` mismatches any real count)
- If `screenOffAtMs > now` → discard; running `Working` (`pauseReason == NONE` only — paused deadline is stale/unchecked) or `Snoozed` deadline `> now + totalSeconds` → discard; `RestBreak` start `> now` → discard. There is no `deadline > now + 1h` unknown-boot rule and no grace period
**No Room/SQLite** — DataStore suffices for two small key-value records. No query, migration, or indexing needs.
---
## Degree of Constraint
| Aspect | Fixed (Hard Constraint) | Flexible (Design Choice) |
|--------|------------------------|--------------------------|
| **Timer clock** | `SystemClock.elapsedRealtime()` only — monotonic, no wall-clock | — |
| **Foreground service type** | `specialUse` (manifest `android:foregroundServiceType="specialUse"`; service started with `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`) | — |
| **State ownership** | Single writer: VisionTimerService | — |
| **DataStore** | Two separate stores (prefs vs session) | — |
| **Break enforcement** | Overlay requires `SYSTEM_ALERT_WINDOW` | EnforcementMode: NOTIFICATION_ONLY / BLOCKER_OVERLAY |
| **Strict mode** | Hold-to-skip on break screen/overlay | Toggleable per user |
| **QS Tile / Widget** | Observe StateFlow, dispatch toggle | Layout, sizes, strings |
| **Notification channels** | Two channels (timer LOW, break HIGH) | Text, actions, icons |
| **Theme** | Three modes (OLED_BLACK, DARK, LIGHT) — no SYSTEM mode | Compose implementation |
| **Engine** | Pure function, deadline-based | Internal state representation |
| **Testing** | Engine unit tests with fake clock | Integration test coverage |
---
## Alternatives Considered
| Alternative | Why Rejected |
|-------------|--------------|
| **WorkManager + periodic work** | Cannot run every second, no foreground UI, no overlay, imprecise timing (±minutes). |
| **AlarmManager exact alarms + BroadcastReceiver** | Foreground service still needed for ongoing notification; alarm overhead; no clean screen-off pause. |
| **Room database for session** | Overkill for single-row snapshot; DataStore simpler, no migration, backup/restore built-in. |
| **SharedPreferences (legacy)** | No Flow, no typed API, main-thread writes, no corruption protection. |
| **Single DataStore for prefs + session** | Cross-contamination: prefs changes would re-emit session snapshot; separate files = independent transactions. |
| **ViewModel-held timer (no service)** | Dies on process death; no overlay, no QS tile, no lock-screen notification, no boot restore. |
| **MediaSession for timer control** | Designed for media playback; actions don't map (pause/resume/break/snooze). |
| **CountDownTimer** | Wall-clock based (`System.currentTimeMillis()`), breaks on time change; no pause/resume with exact remaining. |
| **Compose Multiplatform (Desktop/iOS)** | Out of scope — Android-only for now; engine is pure Kotlin and portable if needed later. |
| **Firebase Remote Config for limits** | PreferenceLimits are compile-time constants; no A/B need, no network dependency. |
---
## Summary
The architecture separates **pure logic** (Engine) from **Android lifecycle** (Service) via a **singleton StateFlow** (StateHolder). This makes the timer testable, the service restartable, and all UIs (app, tile, widget, overlay) consistent observers. DataStore provides robust persistence with per-boot isolation. The foreground service is the sole writer — eliminating races and ensuring the 20-20-20 rule is enforced even when the app is swiped away.