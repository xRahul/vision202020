# Vision 20-20-20 Architecture Review
**Against**: Google "Guide to App Architecture" + "Kotlin Coroutines on Android" (developer.android.com)
**Date**: 2026-12-04

---

## 1. VisionTimerEngine.kt
**Verdict**: **PASS** (with minor concern)

**Gap**: Engine holds `onBreakCompleted` callback — couples domain logic to side-effect (sound). Domain layer should not reference callbacks that invoke platform services.

**Fix**: Replace callback with a `Flow<TimerEvent>` or sealed `TimerCommand` emitted via a channel. Let the Service layer observe and execute side-effects.

```kotlin
// Domain: pure state + events
sealed interface TimerEvent {
    data class BreakCompleted(val audible: Boolean) : TimerEvent
}

class VisionTimerEngine(...) {
    val events = Channel<TimerEvent>(Channel.CONFLATED)
    private fun completeBreak(audible: Boolean) {
        // ...
        events.trySend(TimerEvent.BreakCompleted(audible))
    }
}

// Service: consumes events
serviceScope.launch { engine.events.consumeEach { ... } }
```

**Priority**: P2 (medium) — does not break correctness, but violates "domain layer has no Android deps" principle.

---

## 2. VisionTimerService.kt
**Verdict**: **CONCERN**

**Gap**: 
- Foreground service type `SPECIAL_USE` is a catch-all; Google recommends specific types (`mediaPlayback`, `health`, etc.). For a timer, `shortService` (API 34+) or `mediaPlayback` (pre-34) is more accurate.
- Ticker uses `delay(1000L)` in a `while(isActive)` loop — drift accumulates. Google coroutines guide recommends fixed-rate scheduling via `ScheduledExecutorService` or `Timer` for second-tick precision.
- `restoreJob` and `afterRestore` use `join()` which blocks the coroutine; acceptable but `await()` on `Deferred` is cleaner.
- `serviceScope` is `SupervisorJob() + Dispatchers.Main` — correct structured concurrency.

**Fix**:
```kotlin
// Foreground type (API 34+)
ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE

// Precise ticker — no drift
private fun startTicker() {
    stopTicker()
    val scheduler = ScheduledExecutorService(1)
    tickerJob = serviceScope.launch {
        val runnable = Runnable { engine.tickSecond() }
        scheduler.scheduleAtFixedRate(runnable, 1, 1, TimeUnit.SECONDS)
        invokeOnCompletion { scheduler.shutdown() }
    }
}
```

**Priority**: P1 (high) — foreground type affects Play Store policy; ticker drift causes visible timer inaccuracy.

---

## 3. VisionTimerStateHolder.kt
**Verdict**: **FAIL**

**Gap**: 
- Singleton `object` with `MutableStateFlow` — no single-writer enforcement. Any code can call `setState()` from any thread.
- Google architecture: "Types are responsible for their concurrency policy" and "Single source of truth — only the owner can mutate".
- No thread-safety annotation (`@Volatile` not needed for StateFlow, but writer discipline is missing).

**Fix**: Make it a proper StateHolder with private writer, exposed via interface:
```kotlin
interface TimerStateStore {
    val state: StateFlow<TimerStatus>
    fun updateStatus(status: TimerStatus)
}

class TimerStateStoreImpl : TimerStateStore {
    private val _state = MutableStateFlow<TimerStatus>(TimerStatus.Idle)
    override val state: StateFlow<TimerStatus> = _state
    
    // Single writer — only this class calls updateStatus
    override fun updateStatus(status: TimerStatus) = _state.value = status
}

// Provide via DI (Hilt/Koin) or ServiceLocator, not object
```

**Priority**: P0 (critical) — mutable singleton shared across service, UI, widget breaks SSOT and testability.

---

## 4. PreferencesRepository.kt
**Verdict**: **PASS**

**Gap**: 
- Clamping at read (`.coerceIn()` in `.map()`) AND write — good defense-in-depth.
- Error handling: catches `IOException` and emits `emptyPreferences()` — correct per DataStore guidance.
- Enum parsing with fallback — correct.
- Minor: `preferencesFlow` is cold; each collector re-reads DataStore. Consider `.shareIn(viewModelScope, SharingStarted.WhileSubscribed())` if multiple subscribers (Service + Settings UI).

**Fix**: Add `.shareIn()` for multi-subscriber efficiency:
```kotlin
override val preferencesFlow: Flow<UserPreferences> = dataStore.data
    .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
    .map { ... }
    .shareIn(scope, SharingStarted.WhileSubscribed(), replay = 1)
```

**Priority**: P3 (low) — current code correct; optimization only.

---

## 5. SessionStore.kt
**Verdict**: **CONCERN**

**Gap**: 
- Per-boot isolation via `BootCount` — correct.
- Clock-restart detection (`farFuture`, `screenOffAtMs > now`) — correct but heuristic; relies on `BOOT_COUNT` which returns -1 on some ROMs.
- Race: `save()` called from StateFlow collector (main thread) → `SessionWriteLane.dispatcher` (IO). Single-writer lane exists but `clear()` and `clearLegacy()` bypass it.
- `load()` uses `.first()` on DataStore flow — blocks caller coroutine. Acceptable for one-shot restore.

**Fix**: Route ALL writes through `SessionWriteLane`:
```kotlin
suspend fun clear() = writeLaneDispatcher.launch { dataStore.edit { it.remove(Keys.SESSION) } }
suspend fun clearLegacy(prefsStore: DataStore<Preferences>) = writeLaneDispatcher.launch { ... }
```

**Priority**: P1 (high) — race between `save()` and `clear()` can lose session on rapid stop/start.

---

## 6. OverlayManager.kt
**Verdict**: **CONCERN**

**Gap**: 
- `ComposeView` lifecycle manually driven via custom `OverlayLifecycleOwner` — correct for `TYPE_APPLICATION_OVERLAY` which has no automatic lifecycle.
- Leak risk: `windowContext` created via `createWindowContext()` (API 30+) but never released. If `OverlayManager` instance outlives `Context`, window leaks.
- Config change handled via `onConfigurationChanged` → `updateViewLayout` — correct.
- `dismissOverlay()` calls `removeViewImmediate()` + `disposeComposition()` — correct cleanup.

**Fix**: 
```kotlin
// Tie OverlayManager lifecycle to Service via Service.onDestroy()
class VisionTimerService : Service() {
    override fun onDestroy() {
        overlayManager.dismissOverlay() // Already present
        // Add: explicitly null windowContext ref if stored
    }
}

// Or make OverlayManager implement LifecycleObserver
@OnLifecycleEvent(Lifecycle.Event.ON_DESTROY)
fun onServiceDestroy() = dismissOverlay()
```

**Priority**: P1 (high) — window leak crashes on overlay permission revocation or service restart.

---

## 7. NotificationHelper.kt
**Verdict**: **PASS**

**Gap**: 
- Channels created once in `VisionApplication.onCreate` — correct.
- Channel v2 id (`channel_vision_break_v2`) forces migration — correct.
- Actions use `PendingIntent.getForegroundService()` — correct for API 31+ background start restrictions.
- Strict mode gating actions — correct UX.
- `buildBreakAlertNotification` uses `setWhen()` + `setUsesChronometer(true)` + `setChronometerCountDown(true)` — lets system count down without per-second reposts. Excellent.

**Fix**: None required. Implementation follows Google patterns precisely.

**Priority**: P3 (low) — already exemplary.

---

## 8. SessionWriteLane.kt
**Verdict**: **PASS**

**Gap**: 
- `Dispatchers.IO.limitedParallelism(1)` — correct single-writer lane.
- `@OptIn(ExperimentalCoroutinesApi)` — required for `limitedParallelism`.
- Used consistently for `sessionStore.save()` and `clear()` — but `clearLegacy()` and `SessionStore.clear()` bypass it (see SessionStore review).

**Fix**: Ensure ALL session writes route through this dispatcher (see SessionStore fix).

**Priority**: P1 (high) — only a concern because callers bypass it.

---

## 9. BootCount.kt
**Verdict**: **CONCERN**

**Gap**: 
- `Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)` — documented as "number of times the device has booted".
- Returns -1 on ROMs that don't expose it — handled in `SessionStore.load()`.
- **Not atomic**: `BOOT_COUNT` can be read mid-increment on some OEM builds (rare). No `SharedPreferences` involved — it's a system global, so atomicity is kernel-level.
- Reliability: Works on Pixel/stock Android; some custom ROMs reset or don't increment.

**Fix**: Add fallback boot-id via `/proc/sys/kernel/random/boot_id` (Linux kernel, survives reboots only if not containerized):
```kotlin
fun Context.currentBootCount(): Int {
    val systemCount = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
    if (systemCount != -1) return systemCount
    // Fallback: read kernel boot_id (unique per boot)
    return try {
        File("/proc/sys/kernel/random/boot_id").readText().hashCode()
    } catch (_: Exception) {
        -1
    }
}
```

**Priority**: P2 (medium) — edge case on non-stock ROMs; current heuristic in SessionStore covers most clock-restart scenarios.

---

## Summary Table

| File | Verdict | Biggest Gap | Priority |
|------|---------|-------------|----------|
| VisionTimerEngine.kt | PASS | Callback couples domain to side-effect | P2 |
| VisionTimerService.kt | CONCERN | Foreground type `SPECIAL_USE`; ticker drift | P1 |
| VisionTimerStateHolder.kt | **FAIL** | Mutable singleton, no single-writer enforcement | **P0** |
| PreferencesRepository.kt | PASS | Cold flow re-reads DataStore per subscriber | P3 |
| SessionStore.kt | CONCERN | `clear()` bypasses single-writer lane | P1 |
| OverlayManager.kt | CONCERN | WindowContext leak risk | P1 |
| NotificationHelper.kt | PASS | None | P3 |
| SessionWriteLane.kt | PASS | Callers bypass it | P1 |
| BootCount.kt | CONCERN | ROM-dependent, no fallback | P2 |

---

## Critical Path Fixes (P0/P1)

1. **P0**: Refactor `VisionTimerStateHolder` → DI-scoped `TimerStateStore` with private writer.
2. **P1**: Fix `VisionTimerService` foreground type + precise ticker.
3. **P1**: Route ALL session writes through `SessionWriteLane` (update `SessionStore.clear/clearLegacy`).
4. **P1**: Bind `OverlayManager` lifecycle to Service `onDestroy` for window leak prevention.

---

## Alignment with Google Guides

| Principle | Status |
|-----------|--------|
| Layered architecture (UI/Domain/Data) | ✅ Domain (`VisionTimerEngine`), Data (`PreferencesRepository`, `SessionStore`), UI (Compose) separated |
| Single Source of Truth | ❌ `VisionTimerStateHolder` mutable singleton breaks this |
| Unidirectional Data Flow | ✅ StateFlow from Engine → StateHolder → UI/Service |
| Domain layer purity | ⚠️ Engine has `onBreakCompleted` callback |
| Coroutines main-safety | ✅ `withContext(Dispatchers.IO)` in repo; Service uses `Dispatchers.Main` scope |
| Structured concurrency | ✅ `serviceScope` (SupervisorJob), `SessionWriteLane` |
| Flow hot/cold correctness | ⚠️ `preferencesFlow` cold, multi-subscriber |
| Foreground service best practices | ⚠️ `SPECIAL_USE` type too generic |
| Testing seams | ✅ `timeProvider` lambda, `beforeRestoreLoad`, `restoreJob` exposed for tests |

---

**Overall**: Solid architecture with one critical flaw (StateHolder singleton) and several high-priority runtime risks (ticker drift, write races, window leaks). Fix P0/P1 items before next release.