# Core Algorithms

This document specifies the five core algorithms that power the Vision 20-20-20 timer logic. Each algorithm is described with pseudocode, correctness arguments, edge cases, complexity analysis, and failure modes.

---

## 1. Deadline-Based Timing

### Algorithm Overview

All running timer states (Working, RestBreak, Snoozed) compute a single **absolute deadline** at state entry using `SystemClock.elapsedRealtime()`. A periodic ticker (1-second cadence) compares the current `elapsedRealtime()` to this deadline to derive remaining time and trigger transitions. Because the deadline is absolute and monotonic, missed ticks—due to Doze, CPU throttling, jank, or process death—cannot stretch intervals. The next tick simply sees a smaller (or negative) remaining value and fires the transition immediately.

### Pseudocode

```kotlin
// State entry: compute absolute deadline once
fun enterState(state: TimerState, durationMs: Long): TimerState {
    val now = SystemClock.elapsedRealtime()
    return state.copy(
        deadlineMs = now + durationMs,
        startedAtMs = now
    )
}

// Ticker callback (fires ~every 1 second)
fun onTick(currentState: TimerState): TimerState {
    val now = SystemClock.elapsedRealtime()
    val remainingMs = currentState.deadlineMs - now

    return when {
        remainingMs <= 0 -> transitionOnExpiry(currentState)
        else -> currentState.copy(remainingMs = remainingMs)
    }
}

fun transitionOnExpiry(state: TimerState): TimerState {
    return when (state) {
        is Working -> RestBreak(deadlineMs = SystemClock.elapsedRealtime() + restDurationMs)
        is RestBreak -> Working(deadlineMs = SystemClock.elapsedRealtime() + workDurationMs)
        is Snoozed -> RestBreak(deadlineMs = SystemClock.elapsedRealtime() + restDurationMs)
        else -> throw IllegalStateException("No expiry transition for $state")
    }
}

// Persistence: only deadlineMs and startedAtMs are stored
data class PersistedTimerState(
    val stateType: StateType,
    val deadlineMs: Long,
    val startedAtMs: Long,
    val workAccumulatorMs: Long,
    val pauseReason: PauseReason?
)
```

### Correctness

- **Invariant**: `deadlineMs` is monotonic increasing in `elapsedRealtime()` space. It is set once at state entry and never modified until the next state transition.
- **No drift**: Remaining time is always `deadlineMs - now`. If ticks are delayed, `now` advances, `remainingMs` shrinks accordingly, and the transition fires at the correct absolute instant.
- **Process death survival**: On restart, `DataStoreSessionStore.load()` restores the persisted `TimerStatus` deadlines. The first tick computes `remainingMs` correctly regardless of how long the process was dead.

### Edge Cases

| Case | Handling |
|------|----------|
| `deadlineMs` in past on restore | `remainingMs <= 0` triggers immediate transition on first tick |
| Clock jumps forward (NTP) | `elapsedRealtime()` is monotonic; unaffected |
| Clock jumps backward (user changes time) | `elapsedRealtime()` unaffected; `System.currentTimeMillis()` not used |
| Ticker fires late (Doze, 30s delay) | `remainingMs` negative → immediate transition, no accumulated error |
| Zero/negative duration from prefs | Impossible via prefs: values are coerced to `PreferenceLimits` ranges at read and write (work 10–30 min, rest 15–60 s, natural break 2–15 min, snooze 1–10 min) |

### Complexity

- **Time**: O(1) per tick (single subtraction and comparison)
- **Space**: O(1) — stores only `deadlineMs`, `startedAtMs`, `workAccumulatorMs`, `pauseReason`

### Failure Modes

| Failure | Impact | Mitigation |
|---------|--------|------------|
| `elapsedRealtime()` wraps (≈24.8 days) | `deadlineMs - now` incorrect | Device uptime rarely exceeds wrap; not handled |
| Persisted snapshot corrupted/implausible | Timer fires at wrong time | Validation on load (`DataStoreSessionStore.load()`): current bootCount `-1` ⇒ `null` always (nothing restores); boot-count mismatch, future `screenOffAtMs`, or exact future-anchor bounds (no grace; Working deadline bound only when `pauseReason == NONE`) ⇒ discard |
| Ticker not scheduled | Timer stops | Foreground-service coroutine ticker (`delay(1000)`); the app schedules no AlarmManager alarms |

---

## 2. Natural Break Detection

### Algorithm Overview

A **natural break** is an unintentional pause caused by the screen turning off for a sustained period (≥ `naturalBreakMinutes`, default 5 min). The algorithm distinguishes natural breaks from manual pauses to decide whether to resume the current work cycle or start a fresh one.

- **Screen OFF**: Record `screenOffAtMs = elapsedRealtime()`, set `pauseReason = SCREEN_OFF`.
- **Screen ON**: Compute `offDurationMs = now - screenOffAtMs`.
  - `Working` with `offDurationMs ≥ naturalBreakThresholdMs` and `pauseReason != MANUAL` → **reset work accumulator**, start fresh Working cycle.
  - `Working` screen-off-paused under threshold → `resume()` (re-anchored deadline = now + `remainingAtPauseMs`).
  - `Working` with `pauseReason == MANUAL` → **preserve exact position** (`remainingAtPauseMs` untouched); a manual pause is never auto-resumed on screen-on — only the user (`resume()`) clears it.
  - `RestBreak`/`Snoozed` → countdown advances silently (`advance(audible=false)`); a long screen-off during `Snoozed` (≥ threshold) counts as rest → fresh `Working`.

### Pseudocode

```kotlin
const val DEFAULT_NATURAL_BREAK_MINUTES = 5
val naturalBreakThresholdMs = preferences.naturalBreakMinutes * 60 * 1000

// BroadcastReceiver: ACTION_SCREEN_OFF
fun onScreenOff(currentState: TimerState): TimerState {
    val now = SystemClock.elapsedRealtime()
    return when (currentState) {
        is Working -> currentState.copy(
            pauseReason = PauseReason.SCREEN_OFF,
            screenOffAtMs = now,   // engine records screen-off time
            // Ticker is STOPPED while screen off and never started while screenOffAtMs != 0
            // (service startTickerIfRunning() guard); RestBreak/Snoozed are not paused,
            // their countdowns simply are not ticked until screen-on advance.
        )
        is RestBreak, is Snoozed -> currentState.copy(
            pauseReason = PauseReason.SCREEN_OFF,
            screenOffAtMs = now
        )
        is Paused -> currentState // Already paused
        else -> currentState
    }
}

// BroadcastReceiver: ACTION_SCREEN_ON
fun onScreenOn(currentState: TimerState): TimerState {
    val now = SystemClock.elapsedRealtime()
    val offDurationMs = now - (currentState.screenOffAtMs ?: now)

    return when (currentState) {
        is Working -> when {
            currentState.pauseReason == PauseReason.SCREEN_OFF &&
            offDurationMs >= naturalBreakThresholdMs -> {
                // Natural break: reset accumulator, fresh cycle
                Working(
                    deadlineMs = now + preferences.workDurationMs,
                    startedAtMs = now,
                    workAccumulatorMs = 0,
                    pauseReason = null,
                    screenOffAtMs = null
                )
            }
            currentState.pauseReason == PauseReason.MANUAL -> {
                // Manual pause is preserved exactly: only the user (resume()) clears it.
                // Screen-on does NOT resume a MANUAL pause (remainingAtPauseMs unchanged).
                currentState
            }
            else -> currentState.copy(pauseReason = null, screenOffAtMs = null)
        }
        is RestBreak -> currentState // advance silently; no restart, no pauseReason to clear
        is Snoozed -> if (offDurationMs >= naturalBreakThresholdMs) {
            // Long enough away during Snoozed counts as rest → fresh Working cycle
            Working(deadlineMs = now + preferences.workDurationMs, startedAtMs = now, workAccumulatorMs = 0, pauseReason = null, screenOffAtMs = null)
        } else currentState // advance silently via tick
        is Paused -> currentState // preserved; only resume() clears a manual pause
        else -> currentState
    }
}

// Manual pause button — pause() is Working-ONLY (unpaused Working only): it sets
// pauseReason=MANUAL and remainingAtPauseMs = deadlineMs - now (a duration, >= 0).
// It never sets any screen-off time, and it is a no-op for RestBreak/Snoozed/Idle.
fun onManualPause(currentState: TimerState): TimerState {
    return if (currentState is Working && currentState.pauseReason == PauseReason.NONE)
        currentState.copy(pauseReason = PauseReason.MANUAL, remainingAtPauseMs = currentState.deadlineMs - now)
    else currentState
}

enum class PauseReason { SCREEN_OFF, MANUAL }
```

### Correctness

- **Invariant**: `workAccumulatorMs` tracks total work time in the current cycle. It is reset **only** on natural break (screen off ≥ threshold, reason SCREEN_OFF).
- **Manual pause preservation**: `remainingAtPauseMs` is untouched on screen-on (a MANUAL pause is never auto-resumed); user `resume()` re-anchors `deadlineMs = now + remainingAtPauseMs`.
- **No double-counting**: Screen off during an existing pause (MANUAL) does not overwrite `pauseReason`; screen on uses the original reason.

### Edge Cases

| Case | Handling |
|------|----------|
| Screen off → on < threshold | Resume current state, no accumulator reset |
| Screen off during RestBreak ≥ threshold | No restart: RestBreak advances silently on screen-on (`advance(audible=false)`); a break that ended meanwhile completes silently |
| Screen off during Snoozed ≥ threshold | Counts as rest → fresh `Working` cycle (snooze discarded) |
| Multiple rapid screen toggles | Each off/on pair evaluated independently; threshold prevents churn |
| `naturalBreakMinutes` changed mid-session | Threshold re-read on each screen on; no retroactive effect |
| Device never sleeps (screen always on) | Natural break never triggers; manual pause only |

### Complexity

- **Time**: O(1) per screen event (single subtraction, comparison)
- **Space**: O(1) — adds `screenOffAtMs: Long?`, `pauseReason: PauseReason?` to state

### Failure Modes

| Failure | Impact | Mitigation |
|---------|--------|------------|
| Screen broadcast missed (Doze) | Natural break not detected | `elapsedRealtime()` on next wake computes true off duration |
| `screenOffAtMs` not persisted | Process death loses screen-off time | Persist `screenOffAtMs` and `pauseReason` in `DataStoreSessionStore` |
| Threshold = 0 (user sets 0) | Cannot occur: `naturalBreakMinutes` is coerced to 2–15 at read/write (`PreferenceLimits`), so the minimum threshold is 2 minutes |

---

## 3. Clock-Restart Validation

### Algorithm Overview

On app start (including after process death), `DataStoreSessionStore.load()` validates the persisted session against the current boot. The boot count comes from `Settings.Global.BOOT_COUNT` (`data/session/BootCount.kt`, `-1` if unavailable). The algorithm discards stale sessions that cannot be trusted due to clock restart or boot mismatch.

Rules (`data/session/DataStoreSessionStore.kt`), in order:
0. **Current bootCount unavailable**: if the current boot count is `-1`, `load()` returns `null` unconditionally — NOTHING ever restores (fail-safe; no heuristic fallback, not even when the saved count is also `-1`).
1. **Boot count mismatch** (`snapshot.bootCount != currentBootCount`) → discard (different boot; a saved `-1` also mismatches any real current count).
2. **`screenOffAtMs > now`** (elapsedRealtime) → discard (clock restarted / corrupt).
3. **Exact future-anchor bounds (no grace)**: running `Working` (`pauseReason == NONE` only — a paused Working deadline is stale and unchecked) or `Snoozed` with `deadlineTimestampMs > now + totalSeconds * 1000` → discard; `RestBreak` with `breakStartedTimestampMs > now` → discard.
4. Otherwise → restore session. A `null`/invalid snapshot makes the **service `stopSelf()`** (fresh start only via `ACTION_START`, never on restore failure).

### Pseudocode

```kotlin
data class BootInfo(
    val bootCount: Int,        // Settings.Global.BOOT_COUNT via BootCount.kt (-1 if unavailable)
    val bootTimeMs: Long       // unused by DataStoreSessionStore.load(); kept for context only
)

data class SessionSnapshot(
    val timerState: PersistedTimerState,
    val savedBootCount: Int,
    val savedBootTimeMs: Long,
    val savedAtMs: Long        // System.currentTimeMillis() when saved
)

fun loadSession(): TimerState? {
    val snapshot = DataStoreSessionStore.readSnapshot()
    if (snapshot == null) return null

    val currentBoot = getCurrentBootInfo()
    val nowElapsed = SystemClock.elapsedRealtime()
    val nowWall = System.currentTimeMillis()

    // Rule 0: current boot count unavailable (-1) => null always, nothing ever restores
    if (currentBoot.bootCount == -1) return null

    // Rule 1: Boot count mismatch (definite different boot)
    if (snapshot.savedBootCount != currentBoot.bootCount) {
        return null
    }

    // Rule 2: Future screen-off time = clock restarted / corrupt
    if (snapshot.screenOffAtMs > nowElapsed) {
        return null
    }

    // Rule 3: Exact future anchors, NO grace (Working bound only when pauseReason == NONE;
    // paused Working deadline is stale/unchecked). No 1h/24h checks exist.
    if (futureAnchorImplausible(snapshot.timerState, nowElapsed)) {
        return null
    }

    // Valid: restore state, recompute remaining from deadline
    return restoreTimerState(snapshot.timerState, nowElapsed)
}

fun getCurrentBootInfo(): BootInfo {
    val bootCount = try {
        Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (e: SecurityException) {
        -1 // ROM restricts BOOT_COUNT; treated as unavailable (BootCount.kt)
    }
    return BootInfo(bootCount, bootTimeMs = 0L)
}

fun restoreTimerState(persisted: PersistedTimerState, nowElapsed: Long): TimerState {
    val remainingMs = persisted.deadlineMs - nowElapsed
    return when (persisted.stateType) {
        StateType.WORKING -> Working(
            deadlineMs = persisted.deadlineMs,
            startedAtMs = persisted.startedAtMs,
            workAccumulatorMs = persisted.workAccumulatorMs,
            pauseReason = persisted.pauseReason,
            screenOffAtMs = persisted.screenOffAtMs
        )
        StateType.REST_BREAK -> RestBreak(/* similar */)
        StateType.SNOOZED -> Snoozed(/* similar */)
        StateType.PAUSED -> Paused(/* similar */)
    }
}

// Persist on every state change
fun saveSession(state: TimerState) {
    val snapshot = SessionSnapshot(
        timerState = toPersisted(state),
        savedBootCount = getCurrentBootInfo().bootCount,
        savedBootTimeMs = getCurrentBootInfo().bootTimeMs,
        savedAtMs = System.currentTimeMillis()
    )
    DataStoreSessionStore.writeSnapshot(snapshot)
}
```

### Correctness

- **Boot count match** (with a real current count) guarantees same boot session (Android increments on each boot). A current count of `-1` never restores anything.
- **Exact future-anchor bounds (no grace)** reject impossible anchors: a live process sets a running deadline at most one total ahead of the save time, and a break never starts in the future. A paused Working deadline is stale and unchecked. There are no 1-hour-grace or 24-hour-past checks.
- Codec range validation also rejects corrupt payloads before these rules (totals within producer maxima, `remaining ≤ total`, `bootCount < -1` / negative fields) — see `SessionSnapshotCodec.decode()`.

### Edge Cases

| Case | Handling |
|------|----------|
| First run (no snapshot) | Returns null → service `stopSelf()`s; fresh start only via `ACTION_START` |
| Boot count unavailable (-1) current | `load()` returns null always — nothing restores, no heuristic fallback |
| User changes clock backward 2 hours | Wall-clock change cannot move `elapsedRealtime` deadlines; a restored anchor beyond the exact bound (`> now + total`) → discard (clock restart detected) |
| User changes clock forward 2 hours | `deadlineMs` in past → immediate transition on first tick (correct) |
| Process death + restore within same boot | Boot count matches → restore valid |
| `Build.TIME` not monotonic across boots | Not used for comparison; only boot count is authoritative |

### Complexity

- **Time**: O(1) — constant property reads and comparisons
- **Space**: O(1) — snapshot adds 3 longs + 1 int to persisted data

### Failure Modes

| Failure | Impact | Mitigation |
|---------|--------|------------|
| `Settings.Global.BOOT_COUNT` not available (custom ROM) | Current always -1 → nothing ever restores (fail-safe) | Discard is safe by design: service stops, user/bot action starts fresh via `ACTION_START` |
| Persisted snapshot corrupted to implausible future anchors | Timer could fire at wrong time | Codec range checks reject out-of-range fields; load discards exact-bound violations (deadline/start in the future beyond one total, no grace) |

---

## 4. Preference Changes Mid-Session

### Algorithm Overview

When user updates preferences (work duration, rest duration, natural break minutes) while a timer is running, the current state is **re-anchored** to preserve fairness:

- **Work duration reduced**: If elapsed work in current cycle ≥ new work duration → immediately trigger break transition.
- **Work duration increased**: Extend current deadline by delta.
- **Rest duration reduced**: If elapsed rest ≥ new rest duration for the active break type → immediately complete break, start work.
- **Rest duration increased**: Extend rest deadline by delta for the active break type.
- **Matching duration rule**: A short-duration change never resizes a long break; a long-duration change never resizes a short break. See Algorithm 6 for long-break counter normalization, snooze-type conversion, and idea rotation.
- **Natural break minutes changed**: Takes effect on next screen on/off cycle (no immediate state change).

Re-anchoring derives elapsed time from the **deadline** (`deadlineMs - now`, or `remainingAtPauseMs` when paused — never a persisted tick count/`startedAtMs`), then sets the new remaining/deadline from that elapsed value. (RestBreak elapsed is derived from `breakStartedTimestampMs`.)

### Pseudocode

```kotlin
data class Preferences(
    val workDurationMs: Long,
    val restDurationMs: Long,
    val naturalBreakMinutes: Int,
    val snoozeDurationMs: Long
)

fun updatePreferences(
    currentState: TimerState,
    oldPrefs: Preferences,
    newPrefs: Preferences
): TimerState {
    val now = SystemClock.elapsedRealtime()

    return when (currentState) {
        is Working -> {
            val elapsedWorkMs = now - currentState.startedAtMs
            val newDeadlineMs = currentState.startedAtMs + newPrefs.workDurationMs

            if (elapsedWorkMs >= newPrefs.workDurationMs) {
                // Work duration reduced below elapsed → immediate break
                RestBreak(
                    deadlineMs = now + newPrefs.restDurationMs,
                    startedAtMs = now,
                    workAccumulatorMs = newPrefs.workDurationMs, // Cap at new duration
                    pauseReason = null,
                    screenOffAtMs = null
                )
            } else {
                // Extend or shorten deadline from original anchor
                currentState.copy(deadlineMs = newDeadlineMs)
            }
        }

        is RestBreak -> {
            val elapsedRestMs = now - currentState.startedAtMs
            val newDeadlineMs = currentState.startedAtMs + newPrefs.restDurationMs

            if (elapsedRestMs >= newPrefs.restDurationMs) {
                // Rest duration reduced below elapsed → immediate work
                Working(
                    deadlineMs = now + newPrefs.workDurationMs,
                    startedAtMs = now,
                    workAccumulatorMs = 0,
                    pauseReason = null,
                    screenOffAtMs = null
                )
            } else {
                currentState.copy(deadlineMs = newDeadlineMs)
            }
        }

        is Snoozed -> currentState // Snoozed is NOT re-anchored: updatePreferences leaves it untouched (snooze-pref changes do not move a running snooze)

        is Paused -> {
            // Paused state: update stored durations, deadline unchanged until resume
            currentState // No deadline in Paused; durations apply on resume
        }

        else -> currentState
    }
}

// Preference change listener (SharedPreferences.OnSharedPreferenceChangeListener)
fun onPreferenceChanged(key: String) {
    val currentState = DataStoreSessionStore.load() ?: return
    val oldPrefs = loadOldPreferences() // Cached before change
    val newPrefs = loadCurrentPreferences()

    val newState = updatePreferences(currentState, oldPrefs, newPrefs)
    DataStoreSessionStore.save(newState)
    // Notify UI; no ticker reschedule exists/needed — tickSecond() recomputes from deadline each tick
}
```

### Correctness

- **Deadline-derived elapsed**: elapsed is recomputed from `deadlineMs` (running) or `remainingAtPauseMs` (paused) at re-anchor time; the new deadline is `now + (newTotal - elapsed)`.
- **No time travel**: Deadline moves forward or stays; never moves backward past `now`.
- **Immediate transition fairness**: If new duration ≤ elapsed, transition fires now — user gets no "extra" time from the change.
- **Natural break threshold**: Change takes effect on next screen event; no retroactive re-evaluation.

### Edge Cases

| Case | Handling |
|------|----------|
| Work duration reduced to 0 | Impossible via prefs (coerced 10–30 min at read/write); a reduction below elapsed triggers an immediate break |
| Rest duration reduced to 0 | Impossible via prefs (coerced 15–60 s); a reduction below elapsed rest completes the break immediately |
| Multiple rapid preference changes | Each applies to current `startedAtMs`; cumulative effect correct |
| Preference change during natural break (screen off) | New threshold applies on screen on |
| Snooze duration changed while snoozing | No deadline re-anchor: the running snooze deadline stands; disabling Long Breaks converts a snoozed long break to short (`kind = BreakKind.SHORT`) |
| Long-break settings changed | Counter normalizes to 0 when disabled or `0..interval-1` when enabled; active break resizes only on matching duration change |
| User changes prefs, then force-closes app | Persisted state has new deadline; restore validates normally |

### Complexity

- **Time**: O(1) — arithmetic on current state
- **Space**: O(1) — no additional storage

### Failure Modes

| Failure | Impact | Mitigation |
|---------|--------|------------|
| Preference change not persisted before crash | Old prefs used on restore | Prefs are DataStore writes (suspend); session saves are async on the session write lane |
| Elapsed derivation on restore | Cannot re-anchor correctly if elapsed were tick-counted | No `startedAtMs` is persisted: the codec stores `TimerStatus` fields only (deadline / breakStarted / remainingAtPauseMs); elapsed is recomputed from the deadline |
| Ticker misses a deadline change | Tick fires at old deadline | No `Ticker.reschedule()` exists or is needed: the ticker loop calls `tickSecond()` every 1 s, which recomputes remaining from the (re-anchored) deadline on every tick |

---

## 5. Snooze Handling

### Algorithm Overview

Snooze is a short deferral of the rest break. When the user snoozes, the timer enters `Snoozed` state with a **fixed snooze duration** (from the `snoozeMinutes` pref, default 5 min, range 1–10). The snooze carries its own absolute `deadlineTimestampMs`. The snoozed break keeps its pending `kind: BreakKind` (unless Long Breaks is disabled, which converts it to `SHORT`). On snooze *tick* expiry, the timer transitions to a fresh `RestBreak` using the matching duration from `BreakPlanFactory` (`restDurationSeconds` for short, `longBreakDurationMinutes * 60` for long) and selects a new typed `BreakIdeaId`.

- Snooze is valid from **any session-active state** (`Working`, `RestBreak`, or `Snoozed` — no state gate beyond session-active); each snooze resets the snooze deadline/total to `snoozeMinutes * 60`.
- Natural break during snooze (screen off ≥ threshold, then screen on) → counts as rest → fresh `Working` cycle (not `RestBreak`).
- Manual pause during snooze: `pause()` applies only to `Working`, so it is a no-op in `Snoozed` (deadline stands).

### Pseudocode

```kotlin
const val DEFAULT_SNOOZE_MINUTES = 5

// User taps "Snooze" on RestBreak screen
fun onSnooze(currentState: TimerState, prefs: Preferences): TimerState {
    return when (currentState) {
        is RestBreak -> {
            val now = SystemClock.elapsedRealtime()
            Snoozed(
                deadlineMs = now + prefs.snoozeDurationMs,
                startedAtMs = now,
                pauseReason = null,
                screenOffAtMs = null
            )
        }
        is Snoozed -> {
            // Re-snooze: reset deadline from now
            val now = SystemClock.elapsedRealtime()
            currentState.copy(
                deadlineMs = now + prefs.snoozeDurationMs,
                startedAtMs = now
            )
        }
        else -> Snoozed(deadlineMs = now + prefs.snoozeDurationMs, startedAtMs = now) // any session-active state (Working included); no-op only if no session is active
    }
}

// Snooze expiry (from ticker)
fun onSnoozeExpiry(currentState: Snoozed, prefs: Preferences): TimerState {
    val now = SystemClock.elapsedRealtime()
    return RestBreak(
        deadlineMs = now + prefs.restDurationMs,
        startedAtMs = now,
        pauseReason = null,
        screenOffAtMs = null
    )
}

// Screen off during snooze
fun onSnoozeScreenOff(currentState: Snoozed): TimerState {
    val now = SystemClock.elapsedRealtime()
    return currentState.copy(
        pauseReason = PauseReason.SCREEN_OFF,
        screenOffAtMs = now
    )
}

// Screen on during snooze
fun onSnoozeScreenOn(currentState: Snoozed, prefs: Preferences): TimerState {
    val now = SystemClock.elapsedRealtime()
    val offDurationMs = now - (currentState.screenOffAtMs ?: now)

    return when {
        offDurationMs >= prefs.naturalBreakMinutes * 60 * 1000 -> {
            // Natural break during snooze counts as rest → fresh Working cycle
            Working(
                deadlineMs = now + prefs.workDurationMs,
                startedAtMs = now,
                pauseReason = null,
                screenOffAtMs = null
            )
        }
        else -> currentState.copy(pauseReason = null, screenOffAtMs = null)
    }
}

// Manual pause during snooze: no-op. Snoozed has no MANUAL pause (pause() is Working-only
// and sets a duration, never a screen-off time); the snooze deadline stands unchanged.
fun onSnoozeManualPause(currentState: Snoozed): TimerState = currentState
```

### Correctness

- **Snooze expiry invariant**: Snooze *tick* expiry yields a fresh `RestBreak` of the stored pending type with a new `ideaId` — the user always gets a rest opportunity. A *natural break* during snooze (long screen-off) instead yields fresh `Working` (the time away already counted as rest).
- **Deadline semantics identical**: `Snoozed` uses same `deadlineMs` + ticker pattern as other states; no special-case logic in ticker.
- **Natural break consistency**: Same threshold as Working; RestBreak advances silently, Snoozed fresh-Working on long screen-off.
- **Re-snooze idempotence**: Each snooze press resets deadline from `now`; accumulated snooze time not tracked (by design).

### Edge Cases

| Case | Handling |
|------|----------|
| Snooze duration = 0 | Impossible via prefs (`snoozeMinutes` coerced 1–10); engine also `coerceAtLeast(1)` second on the snooze argument |
| Multiple rapid snooze presses | Each resets deadline; last press wins |
| Snooze → screen off ≥ threshold → screen on | Natural break counts as rest → fresh `Working` (snooze discarded) |
| Snooze → manual-pause attempt → screen off ≥ threshold → screen on | No MANUAL reason exists in Snoozed (pause() is a no-op there); the long screen-off still counts as a natural break → fresh `Working` |
| Preference change (snooze duration) while snoozing | No re-anchor: `Snoozed` untouched by `updatePreferences` (Algorithm 4) |
| Process death during snooze | Restored `deadlineMs`; ticker resumes correctly |

### Complexity

- **Time**: O(1) per event (same as other states)
- **Space**: O(1) — `Snoozed` state adds no new fields beyond base timer state

### Failure Modes

| Failure | Impact | Mitigation |
|---------|--------|------------|
| Snooze button not disabled during snooze | Re-snooze allowed (by design) | No UI disabling exists (no `enabled=` gate on the snooze button in code); the engine handles re-snooze by resetting the deadline |
| Snooze duration > rest duration | User gets longer deferral than rest | No such warning exists in prefs/engine; the `snoozeMinutes` pref (1–10 min) simply applies as-is |
| Ticker misses snooze expiry | Immediate RestBreak on next tick | Deadline-based timing ensures no stretch |

---

## 6. Long-Break Scheduling and Idea Rotation

### Algorithm Overview

Long breaks are opt-in (`longBreaksEnabled`, default false). The engine keeps `shortBreakCount` = completed short breaks since the last long break. A long break is due when `longBreaksEnabled && shortBreakCount + 1 >= longBreakIntervalCycles`. Every break selects a stable `ideaId` from a short or long catalog using a shuffle bag, even when Break Suggestions is off; the UI resolves the ID to localized strings or falls back safely. Persistence records the counter, selected idea, and per-pool last IDs in snapshot v3.

### Pseudocode

```text
on triggerBreak():
  kind = LongBreakPolicy.pendingKind(currentKind, rules, dueFromWorking = state is Working)
  ideaId = if kind.isLong: ideaDeck.nextLong() else: ideaDeck.nextShort()
  plan = BreakPlanFactory.plan(kind, rules, ideaId)
  state = RestBreak(plan.durationSeconds, plan.durationSeconds, now, plan.kind, plan.ideaId)

on completeBreak(kind):
  if LongBreakPolicy.resetsCycleOnCompletion(kind, rules): shortBreakCount = 0
  else: shortBreakCount = LongBreakPolicy.countAfterShortCompletion(rules, shortBreakCount)

on updatePreferences(newRules):
  shortBreakCount = LongBreakPolicy.normalizedCount(newRules, shortBreakCount)
  if state is Snoozed && !newRules.longBreaksEnabled:
    state = state.copy(kind = PreferenceReconciler.snoozedKindAfterUpdate(state.kind, newRules))
  if state is RestBreak && PreferenceReconciler.matchingDurationChanged(state.kind, oldRules, newRules):
    resize anchored to breakStartedTimestampMs, complete if remaining <= 0
  return status or counter changed
```

### Correctness

- The counter always stays in `0..(interval - 1)` after preference normalization; disabling resets it to 0.
- `Snoozed` stores pending break type so snooze expiry cannot convert long to short unless Long Breaks is disabled.
- Active `RestBreak` only resizes when its own duration preference changes; short duration changes never resize a long break and vice versa.
- Picker never repeats the immediately previous ID in a pool and prefers a different category for short tips when available.
- Unknown but syntactically valid IDs resolve to fallback copy; invalid snapshot IDs are rejected.

### Edge Cases

| Case | Behavior |
|------|----------|
| Long breaks disabled mid-session | Active long break finishes; future breaks are short; snoozed long converts to short |
| Interval reduced below counter | Counter clamps to `interval - 1`; next due break may be long sooner |
| Natural break during Working/Snoozed, start/reset/stop | Counter resets to 0 |
| Snooze due long then app killed | Snapshot v3 preserves `Snoozed.kind` (wire `S`/`L`) |
| Snapshot v1/v2 or corrupt fields | Discarded; fresh start (no migration) |
| Process death resets shuffle bag | Last ID persisted separately so immediate repeat is still prevented |

### Complexity

- Scheduling/selection: O(pool size) only when refilling a shuffle bag; ordinary picks O(n) scan over at most 36 short or 12 long IDs.
- Preference normalization: O(1).
- Snapshot size: fixed fields plus at most two 40-char IDs; O(1).

### Failure Modes

| Failure | Impact | Mitigation |
|---------|--------|------------|
| Lost preference update during restore | Counter normalized against stale defaults | Restore applies loaded preferences before saving normalized snapshot; preferences collector saves when snapshot-visible state changes |
| Unknown idea ID after catalog edit | Blank suggestion | UI resolver returns null and shows fixed short guidance or long fallback |
| Malformed ID or oversized duration in snapshot | Corrupt state restored | Codec validates ID regex, count `0..5`, short total `15..60`, long total `60..900` |

---

## Summary Table

| Algorithm | Key Invariant | State Fields Added | Critical Edge Case |
|-----------|---------------|-------------------|-------------------|
| Deadline-Based Timing | `deadlineMs` absolute, monotonic | `deadlineMs`, `startedAtMs` | Missed ticks (Doze) |
| Natural Break Detection | Accumulator reset only on SCREEN_OFF ≥ threshold | `screenOffAtMs`, `pauseReason` | Rapid screen toggles |
| Clock-Restart Validation | Real boot-count match required (current `-1` ⇒ nothing restores); exact future-anchor bounds, no grace | `savedBootCount`, `savedBootTimeMs` | Unknown boot count (-1) |
| Preference Changes | Re-anchor Working from deadline/`remainingAtPauseMs`, RestBreak from `breakStartedTimestampMs`; Snoozed untouched | None (uses existing) | Duration reduced below elapsed |
| Snooze Handling | Tick expiry → fresh RestBreak; natural break on screen-on → fresh Working | Uses base fields only | Natural break during snooze |
| Long-Break Scheduling & Ideas | Counter in `0..interval-1`; pending snooze type preserved; no immediate idea repeat | `shortBreakCount`, `lastShortIdeaId`, `lastLongIdeaId` (snapshot v3) | Disable mid-break; interval shrink; restore with pending long snooze |

---

## Cross-Algorithm Invariants

1. **Single source of time**: `SystemClock.elapsedRealtime()` used everywhere for timer deadlines/anchors (wall-clock changes cannot move a deadline).
2. **Persisted state minimal**: `SessionSnapshot` v3 persists `status` (typed `TimerStatus` fields), `isSessionActive`, `bootCount`, `screenOffAtMs`, `shortBreaksSinceLongBreak`, and last short/long idea IDs; remaining/elapsed values are recomputed from deadlines on load.
3. **Ticker is stateless**: `onTick(state) → newState` pure function. Enables testing and deterministic replay.
4. **No background-thread mutation**: All state transitions happen on the main-thread `TimerSessionController` service scope via ticker or receiver forwarding. Snapshot saves are **async on the session write lane** (`SessionWriteLane` via `SnapshotWriter`); preference writes are suspend DataStore edits.
5. **Foreground service lifecycle**: Ticker is a foreground-service coroutine (`delay(1000)` calling `tickSecond()`); the app schedules no AlarmManager alarms. Service restart re-registers ticker from restored `deadlineMs`.

---

*End of Core Algorithms section*