# Architecture Overview

## Overview

Vision 20-20-20 is an Android foreground-service–driven timer that supports the 20-20-20 rest pattern (every 20 minutes of screen work, look 20 feet away for 20 seconds), with optional rotating suggestions and opt-in long breaks (off by default). The architecture separates **pure domain logic** from **Android lifecycle concerns**, enabling fast unit tests and deterministic behavior across process death, screen-off, and OS service restarts.

Key architectural decisions:
- **Deadline-based state machine** (`VisionTimerEngine`) — no tick accumulation drift; remaining time always derived from `SystemClock.elapsedRealtime()`.
- **`StateFlow` bridge** (`TimerStateStore` / `TimerStateStoreImpl`, exposed via the `VisionTimerService` companion) — single source of truth for UI, Service, Tile, and Widget observers.
- **Foreground service as lifecycle anchor** (`VisionTimerService`) — owns notifications, overlay, screen receiver, widget updates, and session persistence.
- **DataStore for both user prefs and per-boot session snapshot** — separate files prevent cross-contamination.
- **Overlay with own `LifecycleOwner`** — ComposeView in SYSTEM_ALERT_WINDOW survives activity destruction.

---

## System Context Diagram

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                              ANDROID SYSTEM                                   │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────┐ │
│  │  Activity   │  │ QuickSettings│  │   Glance    │  │  Notification       │ │
│  │  Manager    │  │   Tile       │  │   Widget    │  │  Manager            │ │
│  └──────┬──────┘  └──────┬──────┘  └──────┬──────┘  └──────────┬──────────┘ │
│         │                │                │                    │            │
│         ▼                ▼                ▼                    ▼            │
│  ┌─────────────────────────────────────────────────────────────────────────┐│
│  │                        VISION APP PROCESS                                ││
│  │  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐   ││
│  │  │  MainActivity│  │VisionTileSvc│  │VisionGlance │  │   BootRcvr  │   ││
│  │  │  MainViewMdl │  │             │  │   Widget    │  │             │   ││
│  │  └──────┬──────┘  └──────┬──────┘  └──────┬──────┘  └──────┬──────┘   ││
│  │         │                │                │                    │         ││
│  │         └────────────────┼────────────────┼────────────────────┘         ││
│  │                          ▼                ▼                              ││
│  │                   ┌─────────────────────────────────────┐                ││
│  │                   │        TimerStateStore               │                ││
│  │                   │        (singleton StateFlow)         │                ││
│  │                   └─────────────────┬───────────────────┘                ││
│  │                                     │                                    ││
│  │                    ┌────────────────┼────────────────┐                   ││
│  │                    ▼                ▼                ▼                   ││
│  │             ┌──────────┐      ┌──────────┐    ┌──────────┐              ││
│  │             │VisionTimer│     │Preferences│    │ Session  │              ││
│  │             │  Engine   │     │ Repository │    │  Store   │              ││
│  │             │(pure Kotlin)│   │ (DataStore)│   │(DataStore)│             ││
│  │             └──────────┘      └──────────┘    └──────────┘              ││
│  │                    │                ▲                ▲                   ││
│  │                    ▼                │                │                   ││
│  │             ┌─────────────────────────────────────────────┐             ││
│  │             │          VisionTimerService                  │             ││
│  │             │  • Foreground service lifecycle             │             ││
│  │             │  • ScreenStateReceiver (on/off)             │             ││
│  │             │  • NotificationHelper (ticker + break)      │             ││
│  │             │  • OverlayManager (SYSTEM_ALERT_WINDOW)     │             ││
│  │             │  • Widget updater (5s throttle)             │             ││
│  │             │  • SessionStore persistence (on change)     │             ││
│  │             └─────────────────────────────────────────────┘             ││
│  │                                     │                                    ││
│  └─────────────────────────────────────┼────────────────────────────────────┘│
│                                        │                                     │
│  ┌─────────────────────────────────────┼────────────────────────────────────┐│
│  │                        SYSTEM SERVICES                                   ││
│  │  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐    ││
│  │  │  DataStore  │  │ WindowMgr   │  │Notification │  │  Power Mgmt │    ││
│  │  │ (prefs +    │  │(overlay    │  │  Manager    │  │ (foreground │    ││
│  │  │  session)   │  │ permission) │  │             │  │  service)   │    ││
│  │  └─────────────┘  └─────────────┘  └─────────────┘  └─────────────┘    ││
│  └─────────────────────────────────────────────────────────────────────────┘│
└─────────────────────────────────────────────────────────────────────────────┘
```

**External dependencies**: Only Android SDK, Jetpack (DataStore, Lifecycle, Glance), Kotlin Coroutines/Flow. No third-party libraries.

---

## Component Diagram

```
┌──────────────────────────────────────────────────────────────────────────────┐
│                           COMPONENT RESPONSIBILITIES                          │
├──────────────────────────────────────────────────────────────────────────────┤
│                                                                              │
│  ┌─────────────────────┐    ┌─────────────────────┐    ┌─────────────────┐  │
│  │ VisionTimerEngine   │    │ VisionTimerState    │    │ VisionTimer     │  │
│  │ (domain)            │    │ Holder (domain)     │    │ Service (svc)   │  │
│  ├─────────────────────┤    ├─────────────────────┤    ├─────────────────┤  │
│  │ • Pure Kotlin       │    │ • object singleton  │    │ • Foreground Svc│  │
│  │ • No Android deps   │    │ • MutableStateFlow  │    │ • Lifecycle     │  │
│  │ • State machine:    │    │   <TimerStatus>     │    │   anchor        │  │
│  │   Idle/Working/     │    │ • setState() only   │    │ • Screen recv   │  │
│  │   RestBreak/Snoozed │    │   mutation point    │    │ • Notifications │  │
│  │ • Deadline-based    │    │ • Observed by UI,   │    │ • Overlay mgr   │  │
│  │   (elapsedRealtime) │    │   Tile, Widget, Svc │    │ • Widget updater│  │
│  │ • PauseReason enum  │    │                     │    │ • Session persist│  │
│  │   (MANUAL/SCREEN_OFF)                            │    │ • Action dispatch│  │
│  │ • suspend tick()    │    │                     │    │   (start/pause/ │  │
│  │   yields per-sec    │    │                     │    │   reset/toggle) │  │
│  └──────────┬──────────┘    └──────────┬──────────┘    └────────┬────────┘  │
│             │                          │                          │           │
│             │ produces                 │ observes                 │ drives    │
│             ▼                          │                          ▼           │
│  ┌─────────────────────────────────────────────────────────────────────────┐  │
│  │                        DATA LAYER                                        │  │
│  │  ┌─────────────────────┐         ┌─────────────────────┐               │  │
│  │  │ PreferencesRepo     │         │ SessionStore        │               │  │
│  │  │ (DataStore: prefs)  │         │ (DataStore: session)│               │  │
│  │  ├─────────────────────┤         ├─────────────────────┤               │  │
│  │  │ • UserPreferences   │         │ • SessionSnapshot   │               │  │
│  │  │   data class        │         │   (status + boot#   │               │  │
│  │  │ • Clamped to        │         │   + screenOffAtMs)  │               │  │
│  │  │   PreferenceLimits  │         │ • Boot-count guard  │               │  │
│  │  │ • Flow<UserPrefs>   │         │ • Clock-restart     │               │  │
│  │  │ • suspend update*() │         │   detection         │               │  │
│  │  └─────────────────────┘         └─────────────────────┘               │  │
│  └─────────────────────────────────────────────────────────────────────────┘  │
│             ▲                          ▲                          ▲           │
│             │ reads                    │ reads/writes                │ writes  │
│             │                          │                          │           │
│  ┌──────────┴──────────┐    ┌──────────┴──────────┐    ┌──────────┴────────┐  │
│  │ OverlayManager      │    │ VisionTileService   │    │ VisionGlanceWidget│  │
│  │ (overlay)           │    │ (tile)              │    │ (widget)          │  │
│  ├─────────────────────┤    ├─────────────────────┤    ├─────────────────┤  │
│  │ • SYSTEM_ALERT_WINDOW│   │ • Tile.STATE_*      │    │ • GlanceAppWidget │  │
│  │ • ComposeView +     │    │ • Observes StateFlow│    │ • Observes        │  │
│  │   own LifecycleOwner│    │ • Click → toggle/   │    │   StateFlow +     │  │
│  │ • BreakScreenContent│    │   open break        │    │   prefs           │  │
│  │ • Update countdown  │    │ • Strict-mode gate  │    │ • Tap → toggle/   │  │
│  │   via mutableState  │    │   (no skip)         │    │   open break      │  │
│  └─────────────────────┘    └─────────────────────┘    └─────────────────┘  │
│             ▲                          ▲                          ▲           │
│             │ shows/dismisses          │ updates tile              │ updates  │
│             │                          │                          │ widget   │
│  ┌──────────┴──────────────────────────┴──────────────────────────┴────────┐  │
│  │                        NotificationHelper                                 │  │
│  │  • Timer ticker notification (ONGOING, progress, remaining)             │  │
│  │  • Break alert notification (HIGH, full-screen intent → BreakActivity)  │  │
│  │  • Actions: pause/resume/snooze/stop via PendingIntent → Service        │  │
│  └─────────────────────────────────────────────────────────────────────────┘  │
│                                                                              │
└──────────────────────────────────────────────────────────────────────────────┘
```

---

## APIs

### VisionTimerEngine (Pure Domain)

```kotlin
// Input: user prefs + current status + now (elapsedRealtimeMs)
// Output: next TimerStatus (remainingSeconds recomputed from deadline)
suspend fun tick(
    prefs: UserPreferences,
    currentStatus: TimerStatus,
    nowMs: Long
): TimerStatus

// Pause/resume helpers used by Service
fun pause(current: TimerStatus.Working, reason: PauseReason, nowMs: Long): TimerStatus.Working
fun resume(paused: TimerStatus.Working, nowMs: Long): TimerStatus.Working

// Factory for fresh session
fun startNew(prefs: UserPreferences, nowMs: Long): TimerStatus.Working
```

**Design**: Deadline-based state machine with an injectable `timeProvider` (default `android.os.SystemClock.elapsedRealtime()` — the engine does import `android.os.SystemClock`, so it is not Android-free) → testable with a fake clock. Transitions are plain functions; `tickSecond()` is **non-suspend** (the service ticker coroutine calls it every second via `delay(1000)`).

---

### TimerStateStore (Bridge)

```kotlin
interface TimerStateStore {
    val state: StateFlow<TimerStatus>   // read-only for observers
}
interface TimerStateMutator {
    fun updateStatus(status: TimerStatus)   // single-writer mutation point (service only)
}
```

**Contract**: The service (via its `TimerStateStoreImpl` / companion `timerStatus`) calls `updateStatus`. All readers (UI, Tile, Widget, Service) collect `state`. No direct coupling. (There is no `VisionTimerStateHolder` class.)

---

### VisionTimerService (Foreground Service API)

```kotlin
// Intent actions (sent via ContextCompat.startForegroundService)
companion object {
    const val ACTION_START          = "in.rahulja.vision202020.action.START"
    const val ACTION_RESTORE        = "in.rahulja.vision202020.action.RESTORE"
    const val ACTION_PAUSE          = "in.rahulja.vision202020.action.PAUSE"
    const val ACTION_RESUME         = "in.rahulja.vision202020.action.RESUME"
    const val ACTION_RESET          = "in.rahulja.vision202020.action.RESET"
    const val ACTION_STOP           = "in.rahulja.vision202020.action.STOP"
    const val ACTION_SNOOZE         = "in.rahulja.vision202020.action.SNOOZE"
    const val ACTION_TRIGGER_BREAK  = "in.rahulja.vision202020.action.TRIGGER_BREAK"
    const val ACTION_COMPLETE_BREAK = "in.rahulja.vision202020.action.COMPLETE_BREAK"
    const val ACTION_TOGGLE         = "in.rahulja.vision202020.action.TOGGLE"

    // Convenience wrappers returning Boolean (start allowed?)
    fun start(context: Context): Boolean
    fun restore(context: Context): Boolean
    fun pause(context: Context): Boolean
    fun resume(context: Context): Boolean
    fun reset(context: Context): Boolean
    fun stop(context: Context): Boolean
    fun snooze(context: Context): Boolean
    fun triggerBreak(context: Context): Boolean
    fun completeBreak(context: Context, fromBreakUi: Boolean): Boolean
    fun toggle(context: Context): Boolean   // QS tile / widget entry point
}
```

**Extra**: `EXTRA_FROM_BREAK_UI` (Boolean) — strict mode requires this `true` to complete a break.

---

### PreferencesRepository (DataStore)

```kotlin
interface PreferencesRepository {
    val preferencesFlow: Flow<UserPreferences>
    suspend fun updateWorkDuration(minutes: Int)
    suspend fun updateRestDuration(seconds: Int)
    suspend fun updateNaturalBreakMinutes(minutes: Int)
    suspend fun updateSnoozeMinutes(minutes: Int)
    suspend fun updateEnforcementMode(mode: EnforcementMode)
    suspend fun updateStrictMode(enabled: Boolean)
    suspend fun updateSoundEnabled(enabled: Boolean)
    suspend fun updateVibrationEnabled(enabled: Boolean)
    suspend fun updateAppTheme(theme: AppThemeMode)
    suspend fun updateStartOnBoot(enabled: Boolean)
}
```

**Clamping**: Every write clamps to `PreferenceLimits` (work 10–30 min, rest 15–60 s, natural break 2–15 min, snooze 1–10 min). Reads return already-clamped values.

---

### SessionStore (Per-Boot Persistence)

```kotlin
class SessionStore(private val dataStore: DataStore<Preferences>) {
    suspend fun load(currentBootCount: Int, nowElapsedMs: Long): SessionSnapshot?
    suspend fun save(snapshot: SessionSnapshot)
    suspend fun clear()
    suspend fun clearLegacy(prefsStore: DataStore<Preferences>)
}
```

**Boot-count guard**: Restores only if `snapshot.bootCount == currentBootCount`. If boot count unavailable (`-1`), rejects snapshots whose deadline or `screenOffAtMs` is > 1 hour ahead of `nowElapsedMs` (clock restart heuristic).

---

### OverlayManager

```kotlin
class OverlayManager(private val context: Context) {
    fun canDrawOverlays(): Boolean
    fun showBreakOverlay(
        remainingSeconds: Int,
        totalSeconds: Int = 20,
        strictMode: Boolean = false,
        snoozeMinutes: Int = 5,
        appTheme: AppThemeMode = OLED_BLACK,
        onSkip: () -> Unit,
        onSnooze: () -> Unit
    )
    fun updateCountdown(remainingSeconds: Int)
    fun onConfigurationChanged(newConfig: Configuration)
    fun dismissOverlay()
    val isShowing: Boolean
}
```

**Lifecycle**: Creates `OverlayLifecycleOwner` (implements `LifecycleOwner` + `SavedStateRegistryOwner`) → ComposeView gets full Compose lifecycle. `dismissOverlay` runs `ON_PAUSE → ON_STOP → ON_DESTROY` before removing view.

---

### VisionTileService / VisionGlanceWidget

Both observe `VisionTimerService.timerStatus` (StateFlow) and `PreferencesRepository.preferencesFlow`. Tile updates `Tile.state`/`subtitle`; Widget recomposes Glance content. Both respect `strictMode`: during `RestBreak`, tap opens `BreakActivity` instead of toggling.

---

## Data Storage

| Store | File | Schema | Purpose |
|-------|------|--------|---------|
| **User Preferences** | `vision_preferences` (DataStore<Preferences>) | `UserPreferences` (enums + primitives incl. long-break and suggestion prefs) | User-configurable settings. Survives reboot, app update, clear data. |
| **Active Session** | `vision_session` (DataStore<Preferences>) | `SessionSnapshot` encoded as `3\|active\|bootCount\|screenOffAtMs\|shortCount\|lastShortId\|lastLongId\|body` | Survives process death, service restart. **Per-boot only** — discarded on reboot or clock restart. |
| **Boot Count** | `Settings.Global.BOOT_COUNT` (system) | `Int` | Read at restore time; `-1` if unavailable (pre-API 24 or permission). |

**SessionSnapshot encoding** (v3):
```
3|1|12345|0|0|-|-|W:1200:300:1200:NONE:1234567890:0
 ^  ^  ^     ^  ^ ^ ^  ^
 |  |  |     |  | | |  └── body: status-specific fields (R/S include type and idea/pending type)
 |  |  |     |  | | └───── lastLongIdeaId (or -)
 |  |  |     |  | └────── lastShortIdeaId (or -)
 |  |  |     |  └──────── shortBreaksSinceLongBreak
 |  |  |     └─────────── screenOffAtMs (0 = screen on)
 |  |  └───────────────── bootCount at save
 |  └──────────────────── isSessionActive (1/0)
 └─────────────────────── VERSION
```

**No Room/SQLite** — DataStore suffices: single-key prefs + single-key session, both transactional, no query needs.

---

## Degree of Constraint

| Aspect | Fixed (Hard Constraint) | Flexible (Design Choice) |
|--------|------------------------|--------------------------|
| **Foreground service type** | `specialUse` (manifest `android:foregroundServiceType="specialUse"`; started with `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`) | — |
| **Overlay permission** | `SYSTEM_ALERT_WINDOW` (user-granted, Settings intent) | Could fall back to full-screen Activity |
| **Boot completion** | `RECEIVE_BOOT_COMPLETED` → `BootReceiver` clears snapshot, then `ACTION_START` (fresh) | `startOnBoot` pref gates actual start; `ACTION_RESTORE` is a no-op on a live service |
| **Timer precision** | `SystemClock.elapsedRealtime()` (monotonic) | — |
| **State representation** | `TimerStatus` sealed interface (4 states) | Could add `Paused` sub-state |
| **DataStore keys** | `vision_preferences`, `vision_session` | Could merge (but cross-contamination risk) |
| **Widget update throttle** | 5 seconds (battery) | Configurable |
| **Strict mode** | EnforcementMode.BLOCKER_OVERLAY + strictMode = hold-to-skip | Could add biometric/device-admin |
| **Theme modes** | LIGHT, DARK, OLED_BLACK | Extensible enum |
| **Sound/Vibration** | ToneGenerator (`STREAM_ALARM`) + Vibrator via `SoundAlertHelper` (system) | Could use custom audio assets |

---

## Alternatives Considered

| Alternative | Why Rejected |
|-------------|--------------|
| **WorkManager periodic** | Minimum 15-min interval; no sub-minute precision; cannot show overlay or foreground notification reliably. |
| **AlarmManager + BroadcastReceiver** | Exact alarms restricted (API 19+); no foreground service lifecycle; overlay requires service context. |
| **Single DataStore file** | Prefs and session have different lifecycles (prefs persist forever, session per-boot). Merged file caused session leak on prefs change. |
| **Room database** | Overkill for two single-key records; DataStore provides Flow + transactions natively. |
| **SharedPreferences (legacy)** | No Flow support; main-thread blocking; no migration path for session snapshot. |
| **Service-bound Activity for break** | Activity can be killed by system; overlay survives activity destruction and covers lock screen. |
| **Tick-based countdown (remaining-- each second)** | Drift under load; screen-off pauses not exact; restore from persisted remainingSeconds loses elapsed precision. Deadline-based eliminates all three. |
| **EventBus / RxJava / LiveData** | StateFlow is lightweight, built-in, interoperates with Compose/Glance. No extra dependency. |
| **Hilt / Koin DI** | App is small; manual constructor injection keeps graph explicit and testable. |
| **Jetpack Compose for entire UI (no Glance)** | Glance required for home-screen widget; TileService uses remote views. |
| **AccessibilityService for break enforcement** | Over-privileged; requires special permission; overlay is user-grantable and sufficient. |

---

*Generated for Vision 20-20-20 Android app — follows Google Design Doc template.*