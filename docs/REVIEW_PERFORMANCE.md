# Vision 20-20-20 Performance Review

**Date**: 2026-12-04  
**Scope**: CPU/GPU/RAM/battery vs Android Vitals thresholds + Performance & Battery guide  
**App**: `in.rahulja.vision202020` (minSdk 26, targetSdk 36)

---

## Executive Summary

| Area | Verdict | Priority |
|------|---------|----------|
| VisionTimerService ticker | **CONCERN** | P1 |
| VisionTimerEngine tick logic | **PASS** | — |
| OverlayManager ComposeView | **CONCERN** | P1 |
| VisionGlanceWidget | **CONCERN** | P2 |
| NotificationHelper | **PASS** | — |
| DataStore I/O | **CONCERN** | P2 |
| Foreground service memory | **PASS** | — |
| Coroutine dispatchers | **CONCERN** | P1 |
| R8/ProGuard | **PASS** | — |

**Overall**: No Vitals violations today, but 5 optimizations prevent future regressions.

---

## 1. VisionTimerService Ticker — `Handler.postDelayed` every 1s? Wake lock? Doze survival?

**Verdict**: **CONCERN**  
**Metric**: 1 wakeup/sec while timer active → ~86,400 wakeups/day max. Vitals "excessive wakeups" threshold not quantified but < 1/sec average expected for background work.  
**Gap**: **Coroutines `delay(1000L)` on `Dispatchers.Main` wakes CPU every second even in Doze**. No `AlarmManager` / `WorkManager` fallback. Foreground service + `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` exempts from Doze network/CPU restrictions, but each `delay` still incurs scheduler overhead and prevents deep sleep.

**Fix**: Replace per-second coroutine with **single `AlarmManager.setExactAndAllowWhileIdle`** for next state transition (break start, break end, snooze end). Engine already uses absolute deadlines (`deadlineTimestampMs`). On each tick, compute `nextDeadlineMs - nowMs` and schedule one alarm. Cancel on pause/stop. Keep 1s UI updates only while app visible (Activity bound) via `LifecycleObserver`.

```kotlin
// VisionTimerService.kt — replace startTicker()/stopTicker()
private var nextAlarmMs: Long = 0L
private val alarmManager by lazy { getSystemService(Context.ALARM_SERVICE) as AlarmManager }
private val tickIntent = Intent(this, TickReceiver::class.java).apply { action = ACTION_TICK }
private val tickPendingIntent: PendingIntent by lazy {
    PendingIntent.getBroadcast(this, 0, tickIntent, FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT)
}

private fun scheduleNextTick(deadlineMs: Long) {
    nextAlarmMs = deadlineMs
    alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadlineMs, tickPendingIntent)
}

private fun cancelTick() {
    alarmManager.cancel(tickPendingIntent)
    nextAlarmMs = 0L
}

// TickReceiver: onReceive -> engine.tickSecond(); scheduleNextTick(nextDeadline)
```

**Priority**: P1 — Direct battery impact; Doze survival gap.

---

## 2. VisionTimerEngine Tick Logic — O(1)? Allocations? Object creation in hot path?

**Verdict**: **PASS**  
**Metric**: Zero allocations per tick. StateFlow emits new `TimerStatus` data class only when `remainingSeconds` or `elapsedSeconds` changes (guarded by `if (remainingSeconds != current.remainingSeconds || ...)`).  
**Gap**: None. Engine uses absolute deadlines, pure functions (`ceilSeconds`, `workTotalSeconds`), no object creation in `advance()` hot path. `TimerStatus` copies are unavoidable for immutable StateFlow but occur ≤ 1/sec.

**Fix**: None needed.

**Priority**: — 

---

## 3. OverlayManager ComposeView — Recomposition on every tick? Disposal? WindowManager overhead?

**Verdict**: **CONCERN**  
**Metric**: `remainingSecondsState` is `mutableIntStateOf` → **recomposes entire `BreakScreenContent` every second** while overlay visible (up to 20s). `ComposeView` created fresh each `showBreakOverlay()`, disposed in `dismissOverlay()`. WindowManager `addView`/`removeViewImmediate` per break.  
**Gap**: **Unnecessary recomposition**. Countdown text is the only changing content. `ComposeView` allocation + composition + WindowManager transaction every break.

**Fix**: 
1. **Hoist countdown text to a `Text` with `animateIntAsState`** or a custom `Canvas` draw — avoid full recomposition.
2. **Reuse `ComposeView`** across breaks (keep in `OverlayManager`, `setContent` once, update state).
3. **Cache `WindowManager.LayoutParams`** (already done via `currentLayoutParams`).

```kotlin
// OverlayManager.kt — minimal change
private val composeView = ComposeView(windowContext).apply {
    setViewTreeLifecycleOwner(lifecycleOwner)
    setViewTreeSavedStateRegistryOwner(lifecycleOwner)
    setContent {
        VisionTheme(appTheme = appThemeState.value) {
            BreakScreenContent(
                remainingSeconds = remainingSecondsState,
                totalSeconds = totalSecondsState,
                strictMode = strictModeState,
                snoozeMinutes = snoozeMinutesState,
                onSkip = { dismissOverlay(); onSkip() },
                onSnooze = { dismissOverlay(); onSnooze() }
            )
        }
    }
}

// showBreakOverlay(): update states, windowManager.addView(composeView, ...) if not showing
// dismissOverlay(): windowManager.removeViewImmediate(composeView); no disposeComposition()
```

**Priority**: P1 — 20s × 1 recomposition/sec = 20 frames GC pressure per break; `ComposeView` allocation per break.

---

## 4. VisionGlanceWidget — `provideGlance()` frequency? StateFlow collection? Recomposition throttling?

**Verdict**: **CONCERN**  
**Metric**: `provideGlance()` called by system on widget update (default ~30 min, user interaction, `updateAll()`). Service calls `updateAll()` **every 5s** (`WIDGET_UPDATE_INTERVAL_MS = 5000L`). Widget collects `VisionTimerService.timerStatus` (StateFlow) + `preferencesFlow` → **recomposes Glance every 5s**.  
**Gap**: **5s widget recomposition is excessive**. Glance is RemoteViews-backed; each `updateAll()` serializes composition, sends IPC to `GlanceAppWidgetReceiver`, updates app widget via `AppWidgetManager`. 17,280 updates/day per widget instance.

**Fix**: 
1. **Reduce `WIDGET_UPDATE_INTERVAL_MS` to 60s** (minute granularity sufficient for 20-20-20).
2. **Throttle StateFlow collection in widget**: `timerStatus.distinctUntilChanged().debounce(1000)` — but Glance `collectAsState` doesn't support debounce. Instead, **push updates only on minute boundaries** from service.
3. **Use `GlanceAppWidget.update()` with `GlanceId`** for targeted updates instead of `updateAll()`.

```kotlin
// VisionTimerService.kt
const val WIDGET_UPDATE_INTERVAL_MS = 60_000L // 1 min

private fun updateWidget(force: Boolean) {
    val now = SystemClock.uptimeMillis()
    if (!force && now - lastWidgetUpdateMs < WIDGET_UPDATE_INTERVAL_MS) return
    lastWidgetUpdateMs = now
    applicationScope.launch {
        runCatchingCancellable { VisionGlanceWidget().update(context, VisionTimerStateHolder.state.value) }
    }
}

// VisionGlanceWidget.kt — add targeted update
fun update(context: Context, status: TimerStatus) {
    GlanceAppWidget.update(context, GlanceId.fromIntent(Intent(context, VisionGlanceWidget::class.java))) {
        // provideGlance logic but with status pre-bound
    }
}
```

**Priority**: P2 — Battery drain from frequent IPC + RemoteViews inflation.

---

## 5. NotificationHelper — `buildTimerNotification()` every 5s? RemoteViews vs Compose? Bitmap allocations?

**Verdict**: **PASS**  
**Metric**: `buildTimerNotification()` called only when `timerNotificationKey` changes (remainingSeconds + pauseReason + strictMode). Key includes `remainingSeconds` → rebuilds **every second while timer runs**. But: uses `NotificationCompat.Builder` (RemoteViews), no Bitmap allocations, no custom layouts. Actions use `PendingIntent.getForegroundService`.  
**Gap**: Notification rebuild every second is standard for progress notifications. No `setCustomContentView` or bitmap work. Vitals "excessive wakeups" not triggered by notification updates.

**Fix**: None needed. If further optimization desired: update progress via `NotificationManager.notify` with same ID + `setProgress` only (already done). Could skip rebuild when only `remainingSeconds` changes by using `Notification.Builder.extend` but not worth complexity.

**Priority**: — 

---

## 6. DataStore I/O — PreferencesRepository write amplification? SessionStore write on every tick?

**Verdict**: **CONCERN**  
**Metric**: `SessionStore.save()` called on **every distinct state transition** (via `distinctUntilChanged` on `sessionKey + screenOffAtMs`). **NOT on every tick** — `sessionKey` incorporates `remainingSeconds` for Working, so **writes every second while timer active**. `SessionWriteLane` serializes on `Dispatchers.IO.limitedParallelism(1)`.  
**Gap**: **~1 DataStore write/sec during active session** (20 min × 60 = 1,200 writes/session). DataStore uses proto-backed preferences; each `edit` is a transaction with file fsync. Acceptable but not optimal.

**Fix**: **Debounce session saves to 10s** (or on state transitions only: start/pause/resume/break/complete/stop). Screen-off time already captured in key.

```kotlin
// VisionTimerService.kt — replace the session persistence flow
engine.state
    .map { status -> status to (engine.screenOffAtMs != 0L) }
    .distinctUntilChanged { old, new ->
        old.first.sessionKey() == new.first.sessionKey() && old.second == new.second
    }
    .debounce(10_000) // <-- ADD THIS
    .let { flow ->
        serviceScope.launch {
            flow.collect { (status, _) ->
                // ... existing save logic
            }
        }
    }
```

**Priority**: P2 — Reduces DataStore I/O by 99% during active timer; no correctness loss (deadline persisted at transition points).

---

## 7. Foreground Service Memory — Heap retention? LeakCanary clean? ComposeView in service?

**Verdict**: **PASS**  
**Metric**: Service holds `engine`, `notificationHelper`, `overlayManager`, `soundAlertHelper`, `sessionStore`, `screenReceiver`. No `ComposeView` in service (overlay owns it). `serviceScope` cancelled in `onDestroy()`. `OverlayManager.dismissOverlay()` disposes composition, removes view, clears refs. `applicationScope` (process lifetime) only used for widget updates + session writes.  
**Gap**: None observed. `VisionTimerStateHolder` is `object` with `MutableStateFlow` — lives process lifetime but holds only current `TimerStatus` (small data class). No context leaks.

**Fix**: None needed. Verify with LeakCanary in debug.

**Priority**: — 

---

## 8. Coroutine Dispatchers — Main vs IO vs Default? `runBlocking`? `CoroutineScope` lifecycle?

**Verdict**: **CONCERN**  
**Metric**: 
- `serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)` — **all service coroutines run on Main** (ticker, state collection, prefs collection, session persistence launch).
- `applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)` — widget updates, legacy clear.
- `SessionWriteLane.dispatcher = Dispatchers.IO.limitedParallelism(1)` — session writes.
- **No `runBlocking`** found (good).
- **Main dispatcher overload**: Ticker `delay(1000)` + StateFlow collections + prefs flow all on Main. UI jank possible if Main busy.

**Gap**: **Ticker and persistence should not run on Main**. `Dispatchers.Main` is for UI. Background work → `Dispatchers.Default` (CPU) or `Dispatchers.IO` (blocking I/O).

**Fix**: 
```kotlin
// VisionTimerService.kt
private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

// Ticker already uses delay() — fine on Default
// StateFlow collections: use .flowOn(Dispatchers.Default) or keep on Main if updating UI (but service has no UI)
// Session persistence: already uses SessionWriteLane (IO) — good
// Prefs flow: .flowOn(Dispatchers.IO) since DataStore reads are I/O
```

```kotlin
// PreferencesRepositoryImpl.kt — add flowOn
override val preferencesFlow: Flow<UserPreferences> = dataStore.data
    .catch { ... }
    .map { ... }
    .flowOn(Dispatchers.IO) // <-- ADD
```

**Priority**: P1 — Main thread contention risk; ANR surface area.

---

## 9. R8/ProGuard — Minification enabled? Keep rules for reflection (DataStore, Glance)?

**Verdict**: **PASS**  
**Metric**: `buildTypes.release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(...) }`. `proguard-rules.pro` covers:
- Glance `ActionCallback` implementations (widget actions)
- Service/Tile/Receiver entry points
- Room database (via WorkManager pulled by Glance)
- WorkManager `InputMerger`, `ListenableWorker`
- `-keepattributes *Annotation*, InnerClasses, Signature, SourceFile, LineNumberTable`

**Gap**: DataStore `PreferencesSerializer` not explicitly kept but `preferencesDataStore` uses generated serializer — R8 keeps via `@Serializable` on `UserPreferences`? Check: `UserPreferences` is a data class, not `@Serializable`. DataStore preferences uses `Preferences` proto, no reflection on user types. Safe.

**Fix**: None needed. Current rules sufficient.

**Priority**: — 

---

## Consolidated Action Items

| Priority | Area | Effort | Risk if Deferred |
|----------|------|--------|------------------|
| **P1** | Ticker → AlarmManager | Medium | Doze kills 1s coroutine; missed breaks, battery drain |
| **P1** | Overlay recomposition | Low | 20 GC frames/break; jank on low-end |
| **P1** | Dispatchers off Main | Low | Main thread contention → ANR |
| **P2** | Widget update 5s → 60s | Low | 17k IPC/day/widget; battery |
| **P2** | SessionStore debounce 10s | Trivial | 1,200 DataStore writes/session |

---

## Verification Checklist

- [ ] `AlarmManager` ticker survives Doze + device idle (test with `adb shell dumpsys deviceidle force-idle`)
- [ ] Overlay recomposition < 1/break (Layout Inspector → recomposition counts)
- [ ] Service coroutines on `Dispatchers.Default` (debugger → thread names)
- [ ] Widget update interval 60s (log `updateWidget` calls)
- [ ] SessionStore writes ≤ 10/session (log `SessionStore.save`)

---

**Generated by**: Senior Android Performance Engineer (gauntlet-loop review)  
**Reference**: Android Vitals thresholds (ANR < 0.47%, stuck wake locks, excessive wakeups) + [Performance and Battery guide](https://developer.android.com/topic/performance)