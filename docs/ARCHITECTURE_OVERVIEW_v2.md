# Architecture Overview

## Overview

Vision 20-20-20 is an Android foreground-service–driven timer for the 20-20-20 rest pattern (20 minutes of work, a 20-second look-away break, optional long breaks). The codebase is a single Gradle module organized into layered packages with a manual composition root:

- **`domain/`** — pure Kotlin/coroutines types, policies, ports and the stateful `VisionTimerEngine`. No Android, DataStore, Compose or service imports; guarded by `ArchitectureDependencyTest`.
- **`data/`** — DataStore adapters (`DataStorePreferencesRepository`, `DataStoreSessionStore`), snapshot codec (`SessionSnapshotCodec`) and boot count helper (`BootCount`). The sequential `SessionWriteLane` lives in `domain/session/`.
- **`platform/`** — Android adapters for notifications (`NotificationHelper` + content/action factories + injected `NotificationTargets`), overlay (`OverlayManager` composed of `OverlayStatusAdapter` + `OverlayWindowHost`), sound (`ToneSoundPlayer`), vibration (`AndroidVibrationPlayer`) and device state (`AndroidKeyguardState`). Manifest-declared Android components stay in their original packages: `VisionTileService` (`tile/`), `VisionGlanceWidget` (`widget/`), `VisionTimerService`/`BootReceiver` (`service/`).
- **`service/`** — thin `VisionTimerService` Android adapter plus the extracted session controller and collaborators (`TimerSessionController`, `SessionRestorer`, `SnapshotWriter`, `TickerController`, `BreakDeliveryCoordinator`, `ServiceTimerCommands`, `AndroidTimerServiceHost`, `ScreenStateReceiver`). The `service` package name is manifest-compatible and intentionally preserved.
- **`ui/`** — Compose screens, stateless section composables, state holders (`MainViewModel`, `BreakViewModel`), shared `TimerPresentation` (`ui/text/`) and overlay content view (`ui/overlay/BreakOverlayView.kt`) built from immutable UI state. `TimeFormatter` and shared `StatusPresentation` live in `domain/timer/`.
- **`app/`** — `AppContainer` composition root owned by `VisionApplication`; wires repositories, the shared `TimerStateStoreImpl`, monotonic clock, `TimerCommands`, platform adapters, `AppNavigation` and the service controller/delivery graph.

The dependency direction is enforced by `ArchitectureDependencyTest`: `domain` imports only Kotlin/coroutines/JDK and `domain.*`; `data` imports only data/domain/Android libraries; `platform` imports only platform/domain/Android libraries (never UI, service, data or surfaces); `service` imports domain/platform/app/Android (never UI, data, tile or widget); `ui` imports domain/app/Android/Compose libraries (never service, platform, data, overlay internals or static service access); `tile`/`widget` use domain/app and widget presentation/theme only (never service/data/platform internals). `app` is the composition root and may import concrete implementations. Interfaces exist only at external boundaries (time, timer state, preferences, session persistence, timer commands, timer host, notifications, overlay, sound, vibration, widget updates, keyguard, screen-state source).

**Core invariant**: The engine owns timer state; `TimerSessionController` is the single writer that publishes it to the process-wide `TimerStateStore`. Activities/ViewModels, tile and widget observe `StateFlow<TimerStatus>` and dispatch through `TimerCommands`; the overlay observes `OverlayPresentation` pushed by `BreakDeliveryCoordinator` and reports skip/snooze back through controller callbacks. No surface mutates state directly.

---

## System Context Diagram

**External touchpoints**

- **User**: Main app (start/pause/resume/reset/stop/take break, settings), Quick Settings tile (toggle, status glance), Glance widget (toggle, status glance), Break screen/overlay (hold-to-skip in strict mode, snooze), notification actions (start, pause/resume, take break, snooze, complete when non-strict, stop).
- **OS**: `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` → `BootReceiver`; `SCREEN_ON/OFF` / `USER_PRESENT` → `ScreenStateReceiver` → `TimerSessionController`; foreground-service start restrictions (API 31+) → `ServiceTimerCommands` returns `false`; full-screen intent → `BreakActivity`.
- **Time**: `SystemClock.elapsedRealtime()` is the only clock used for deadlines (injected into the engine as `timeProvider`) — immune to wall-clock changes, NTP, timezone or user edits.

---

## Component Diagram & Responsibilities

**Write path**

```text
Surface (Compose screen / tile / widget / notification / overlay)
        │  TimerCommands port (ServiceTimerCommands builds service intents)
        ▼
VisionTimerService (lifecycle + intent mapping + foreground calls only)
        │
        ▼
TimerSessionController
  ├─ VisionTimerEngine (pure Kotlin, StateFlow<TimerStatus>)
  ├─ TickerController          (1 s deadline translation; stops on screen-off)
  ├─ SessionRestorer           (4 s bounded restore + pending-command coordination)
  ├─ SnapshotWriter            (single-lane snapshot saves)
  └─ BreakDeliveryCoordinator  (notification/overlay/sound/widget delivery state)
        │
        ▼
TimerStateMutator → AppContainer.timerStateStore (StateFlow<TimerStatus>)
        │
        ├─► UI ViewModels / Compose screens
        ├─► VisionTileService  (TileStatusMapper)
        └─► VisionGlanceWidget (TimerPresentation)

BreakDeliveryCoordinator ──► BreakOverlay port (OverlayManager: OverlayStatusAdapter + OverlayWindowHost)
```

**Domain ownership**

| Owner | Responsibility |
|---|---|
| `VisionTimerEngine` | Deadline-based state machine; consumes `TimerRules`, not full `UserPreferences` |
| `LongBreakPolicy`, `PreferenceReconciler`, `BreakPlanFactory` | Long-break counter/due rules, mid-session preference reconciliation, break plan selection |
| `BreakIdeaCatalog`, `BreakIdeaId`, `BreakIdeaDeck` | Stable idea IDs, shuffle-bag rotation without immediate repeat |
| `BreakActionPolicy` | Strict-mode action decisions shared by notification, tile, widget, break screen and session controller |
| `SessionSnapshot`, `SessionSnapshotCodec` | Snapshot model and v3 wire validation |
| `StatusPresentation`, `TimeFormatter` (domain/timer), `TimerPresentation` (ui/text) | Shared status classification/formatting and surface-specific labels for glanceable surfaces |
| `StrictSafePreferences`, `strictSafeOnError` | Fail-closed preference error policy shared by service, ViewModels and surfaces |

**Threading**

| Component | Thread | Notes |
|---|---|---|
| `VisionTimerEngine` | Caller's thread (pure Kotlin) | State exposed as `StateFlow`; no Android calls |
| `TimerSessionController` | Main (`serviceScope = SupervisorJob + Dispatchers.Main`) | Owns command ordering, restore coordination, ticker and delivery ordering |
| `TickerController` | Main service scope | Coroutine `delay(1000)` loop; stopped while screen is off |
| DataStore repositories (`DataStorePreferencesRepository`, `DataStoreSessionStore`) | IO dispatcher (DataStore) | Suspend reads/writes; `SnapshotWriter` serializes saves on `domain.session.SessionWriteLane` |
| `OverlayManager` (`OverlayStatusAdapter` + `OverlayWindowHost`) | Main (WindowManager) | Hosts injected content View with its own `LifecycleOwner`; disposition stays on main |
| `VisionTimerService` | Main (service lifecycle) | Thin Android adapter; `onStartCommand` delegates to controller |
| `BootReceiver` / `ScreenStateReceiver` | Main (broadcast) | Minimal work; forward to service/controller |

---

## API Design Principles

- **Single writer**: `TimerSessionController` owns mutations via the engine and publishes state through `TimerStateMutator`; the store is app-scoped and injected by `AppContainer`.
- **Passive observers**: UI, tile and widget read `StateFlow<TimerStatus>` and dispatch through `TimerCommands`; the overlay reads `OverlayPresentation` via the `BreakOverlay` port — no static service companion access from UI (enforced by `ArchitectureDependencyTest`).
- **Pure engine**: `VisionTimerEngine` is pure Kotlin, takes `TimerRules` and an injectable `timeProvider`, and exposes state as `StateFlow`; side effects (persistence, notifications, overlay, sound) happen in controllers/adapters after transitions.
- **Narrow ports**: `PreferencesRepository`, `SessionRepository`, `TimerCommands`, `TimerStateStore`/`TimerStateMutator` are boundary interfaces; internal policies are concrete objects.
- **Manifest components preserved**: `VisionTimerService`, `BreakActivity`, `VisionTileService`, `VisionGlanceWidget` and `BootReceiver` keep their class names/package for upgrade compatibility.

### VisionTimerEngine — Pure State Machine

- **Inputs**: `TimerRules` (only engine-relevant settings), injected monotonic `timeProvider: () -> Long`, optional `BreakIdeaDeck`.
- **Output**: `StateFlow<TimerStatus>` (`Idle`, `Working`, `RestBreak` with `kind: BreakKind` + `ideaId: BreakIdeaId?`, `Snoozed` with `kind: BreakKind`).
- **Behavior**: `start()`, `pause()`, `resume()`, `reset()`, `stop()`, `triggerBreak()`, `completeBreak()`, `snooze()`, `onScreenOff()`, `onScreenOn()`, `tickSecond()`, `updateRules()`, `updatePreferences()`, `restore(snapshot)`.
- **Deadline-based**: running states carry an absolute `elapsedRealtime` deadline; ticks only translate the deadline into display values.

### VisionTimerService — External Entry Points

- **Exposed**: read-only `StateFlow<TimerStatus>` from `AppContainer.timerStateStore`; service intent actions (`ACTION_START`, `RESTORE`, `PAUSE`, `RESUME`, `RESET`, `STOP`, `SNOOZE`, `TRIGGER_BREAK`, `COMPLETE_BREAK`, `TOGGLE`).
- **Returns**: `TimerCommands` methods return `Boolean`; `false` means Android denied the foreground-service start.
- **Internal**: on each action → `TimerSessionController` → engine transition → state publish → `SnapshotWriter`/`BreakDeliveryCoordinator` side effects. Confirmation/restore rules live in `SessionRestorer` and controller command epochs, not in the Activity or service adapter.

### PreferencesRepository — User Settings

- **Flow**: `preferencesFlow: Flow<UserPreferences>` — reactive single source; DataStore-backed `DataStorePreferencesRepository`.
- **Mutations**: typed suspend setters per field (`updateWorkDuration`, `updateRestDuration`, `updateNaturalBreakMinutes`, `updateSnoozeMinutes`, `updateEnforcementMode`, `updateStrictMode`, `updateSoundEnabled`, `updateVibrationIntensity`, `updateAppTheme`, `updateStartOnBoot`, `updateLongBreaksEnabled`, `updateLongBreakIntervalCycles`, `updateLongBreakDurationMinutes`, `updateBreakSuggestionsEnabled`).
- **Validation**: `PreferenceLimits` clamps at read and write; unrecognized enum strings fall back to defaults.
- **Fail-closed**: consumers use shared `strictSafeOnError`/`strictSafeCopy`; unloaded or failed preferences never leave strict mode open.

### SessionRepository — Per-Boot Persistence

- **Snapshot**: `SessionSnapshot(status, isSessionActive, bootCount, screenOffAtMs, shortBreaksSinceLongBreak, lastShortIdeaId, lastLongIdeaId)`, encoded as v3 pipe format by `SessionSnapshotCodec`.
- **Load**: `DataStoreSessionStore.load(currentBootCount, nowElapsedMs)` validates boot identity and clock-restart bounds; invalid snapshots return `null`.
- **Save/Clear**: serialized through `SessionWriteLane`; explicitly cleared on `STOP` and by `BootReceiver` on boot/package-replace. Load validation rejects invalid/clock-restart snapshots by returning `null`; it does not itself overwrite the stored key.
- **Storage**: DataStore `vision_session`; preferences live in separate `vision_preferences` DataStore.

### OverlayManager — Break Blocker

- **Composition**: `OverlayManager` implements the `BreakOverlay` port using `OverlayStatusAdapter` (immutable `OverlayPresentation` state) and `OverlayWindowHost` (WindowManager attach/update/detach). Content View creation comes from an injected `OverlayViewFactory` wired to `ui/overlay/BreakOverlayView.kt`.
- **Gate**: `Settings.canDrawOverlays(context)` — requires `SYSTEM_ALERT_WINDOW`; while the keyguard is locked the controller/delivery chooses the full-screen notification instead.
- **Show/Update/Dismiss**: updates countdown on state/tick changes; dismisses on break completion, snooze, controller stop/destroy, or stale-window/permission-loss configuration failures.

---

## Data Storage Overview

| Store | File | Scope | Contents | Retention |
|---|---|---|---|---|
| **Preferences** | `vision_preferences` (DataStore) | App-wide, survives backup/restore | All user settings (durations, modes, theme, sound, vibration, start-on-boot, long breaks, suggestions) | Indefinite |
| **Session** | `vision_session` (DataStore) | Per-boot | `SessionSnapshot` v3: status, break kind/idea IDs, long-break counter, bootCount, screenOffAtMs | Cleared on STOP and boot/package-replace; invalid loads return null |
| **Boot Count** | `Settings.Global.BOOT_COUNT` read via `data/session/BootCount.kt` (`-1` if unavailable) | Per-boot | System boot counter scoping the saved snapshot | System-managed |

**Clock-restart detection** (`DataStoreSessionStore.load`, exact bounds, no grace):

- Current bootCount `-1` → `null` unconditionally.
- `snapshot.bootCount != currentBootCount` → discard.
- `screenOffAtMs > now` → discard; running `Working` (`pauseReason == NONE` only) or `Snoozed` deadline `> now + totalSeconds` → discard; `RestBreak` start `> now` → discard.

**No Room/SQLite** — DataStore suffices for two small key-value records. No query, migration or indexing needs.

---

## Degree of Constraint

| Aspect | Fixed (Hard Constraint) | Flexible (Design Choice) |
|---|---|---|
| **Timer clock** | `SystemClock.elapsedRealtime()` only — monotonic, no wall-clock | — |
| **Foreground service type** | `specialUse` manifest declaration; `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` | — |
| **State ownership** | Single writer `TimerSessionController`; app-scoped store in `AppContainer` | Exact observer layout |
| **Layering** | `domain` pure Kotlin; `ui` never imports service/overlay internals | Package internals, composable splits |
| **DataStore** | Two separate stores (prefs vs session) | Key naming inside store |
| **Break enforcement** | Overlay requires `SYSTEM_ALERT_WINDOW`; strict mode requires hold-to-skip on break screen | `EnforcementMode`: NOTIFICATION_ONLY / BLOCKER_OVERLAY |
| **Strict mode** | Fail-closed when preferences unloaded; hold-to-skip on break screen/overlay | Toggleable per user |
| **QS Tile / Widget** | Observe StateFlow; strict-mode tap opens break screen instead of skipping | Layout, sizes, strings |
| **Notification channels** | Two channels (timer LOW, break HIGH); IDs owned by `NotificationChannels` | Text, actions, icons |
| **Theme** | Three modes (OLED_BLACK, DARK, LIGHT) | Compose implementation |
| **Engine** | Pure Kotlin, deadline-based, typed `BreakKind`/`BreakPlan` | Internal state representation |
| **Testing** | Engine/policy tests with fake clock; Compose/Robolectric boundary tests; architecture dependency test | Test split |

---

## Alternatives Considered

| Alternative | Why Rejected |
|---|---|
| **WorkManager + periodic work** | Cannot run every second, no foreground UI, no overlay, imprecise timing (±minutes). |
| **AlarmManager exact alarms + BroadcastReceiver** | Foreground service still needed for ongoing notification; alarm overhead; no clean screen-off pause. |
| **Room database for session** | Overkill for single-row snapshot; DataStore simpler, no migration, backup/restore built-in. |
| **SharedPreferences (legacy)** | No Flow, no typed API, main-thread writes, no corruption protection. |
| **Single DataStore for prefs + session** | Cross-contamination: prefs changes would re-emit session snapshot; separate files = independent transactions. |
| **ViewModel-held timer (no service)** | Dies on process death; no overlay, no QS tile, no lock-screen notification, no boot restore. |
| **Multi-module Gradle split / Hilt now** | Stronger compiler boundaries unnecessary for a 6k-line app; single-module layered packages plus architecture test keep migration risk low. Revisit if modules/team grow. |
| **CountDownTimer** | Wall-clock based, breaks on time change; no pause/resume with exact remaining. |
| **Firebase Remote Config for limits** | `PreferenceLimits` are compile-time constants; no A/B need, no network dependency. |

---

## Summary

The refactored architecture separates pure timer domain rules (`domain/`), persistence adapters (`data/`), Android platform integrations (`platform/`, `service/`), and Compose UI (`ui/`) behind a manual `AppContainer` composition root. `TimerSessionController` owns session lifecycle/concurrency and publishes state through the app-scoped `TimerStateStore`; surfaces share `TimerPresentation` and `BreakActionPolicy` instead of duplicating status/strict-mode logic. DataStore provides robust persistence with per-boot isolation, and the foreground service remains the sole writer so the 20-20-20 rule is enforced even when the app is swiped away.
