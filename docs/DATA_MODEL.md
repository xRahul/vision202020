# Data Model & State Transitions

## Entity Definitions

### TimerStatus (Sealed Interface)

Represents the current state of the 20-20-20 timer. Four concrete states:

| State | Fields | Description |
|-------|--------|-------------|
| `Idle` | — | Timer not running; no session active |
| `Working` | `remainingSeconds: Int`, `elapsedSeconds: Int`, `totalSeconds: Int`, `pauseReason: PauseReason`, `deadlineTimestampMs: Long`, `remainingAtPauseMs: Long` | Active work period counting down |
| `RestBreak` | `remainingSeconds: Int`, `totalSeconds: Int`, `breakStartedTimestampMs: Long`, `kind: BreakKind = BreakKind.SHORT`, `ideaId: BreakIdeaId? = null` | Short or long rest break counting down; `kind` is typed (`SHORT`/`LONG`, wire `S`/`L`); `ideaId` is a stable typed ID that selects localized suggestion copy |
| `Snoozed` | `remainingSeconds: Int`, `totalSeconds: Int`, `deadlineTimestampMs: Long`, `kind: BreakKind = BreakKind.SHORT` | Break deferred; `kind` remembers the pending break type |
| `BreakKind` | `SHORT`, `LONG` | Typed break kind; `isLong` and `wireChar` (`S`/`L`) derive from it |
| `BreakPlan` | `kind: BreakKind`, `durationSeconds: Int`, `ideaId: BreakIdeaId?` | Atomic break decision produced by `BreakPlanFactory` |

### PauseReason (Enum)

| Value | Meaning |
|-------|---------|
| `NONE` | Not paused (working normally) |
| `MANUAL` | User tapped pause |
| `SCREEN_OFF` | Screen turned off; auto-paused |

### SessionSnapshot

Persisted snapshot for `DataStore` survival across process death.

```kotlin
data class SessionSnapshot(
    val status: TimerStatus,
    val isSessionActive: Boolean,
    val bootCount: Int,
    val screenOffAtMs: Long,
    val shortBreaksSinceLongBreak: Int = 0,
    val lastShortIdeaId: String? = null,
    val lastLongIdeaId: String? = null
)
```

| Field | Type | Purpose |
|-------|------|---------|
| `status` | `TimerStatus` | Current timer state |
| `isSessionActive` | `Boolean` | True if a 20-20-20 session is in progress |
| `bootCount` | `Int` | `Settings.Global.BOOT_COUNT` at save time (`-1` if unavailable); scopes the snapshot to one boot |
| `screenOffAtMs` | `Long` | `elapsedRealtime` at screen-off (`0` = screen on); used for auto-resume logic |
| `shortBreaksSinceLongBreak` | `Int` | Completed short breaks since the last long break (`0..5`) |
| `lastShortIdeaId` | `String?` | Last short suggestion ID; prevents an immediate repeat after restore |
| `lastLongIdeaId` | `String?` | Last long idea ID; prevents an immediate repeat after restore |

### UserPreferences

All user-configurable settings persisted via `DataStore<Preferences>`.

```kotlin
data class UserPreferences(
    val workDurationMinutes: Int = 20,
    val restDurationSeconds: Int = 20,
    val naturalBreakMinutes: Int = 5,
    val snoozeMinutes: Int = 5,
    val enforcementMode: EnforcementMode = EnforcementMode.BLOCKER_OVERLAY,
    val strictMode: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrationIntensity: VibrationIntensity = VibrationIntensity.MEDIUM,
    val appTheme: AppThemeMode = AppThemeMode.OLED_BLACK,
    val startOnBoot: Boolean = false,
    val longBreaksEnabled: Boolean = false,
    val longBreakIntervalCycles: Int = 3,
    val longBreakDurationMinutes: Int = 5,
    val breakSuggestionsEnabled: Boolean = true
)
```

| Field | Default | Range / Values |
|-------|---------|----------------|
| `workDurationMinutes` | 20 | 10–30 |
| `restDurationSeconds` | 20 | 15–60 |
| `naturalBreakMinutes` | 5 | 2–15 |
| `snoozeMinutes` | 5 | 1–10 |
| `enforcementMode` | BLOCKER_OVERLAY | `BLOCKER_OVERLAY`, `NOTIFICATION_ONLY` |
| `strictMode` | false (runtime fails closed to true until preferences load) | — |
| `soundEnabled` | true | — |
| `vibrationIntensity` | MEDIUM | `OFF`, `LOW`, `MEDIUM`, `HIGH` |
| `appTheme` | OLED_BLACK | `LIGHT`, `DARK`, `OLED_BLACK` |
| `startOnBoot` | false | — |
| `longBreaksEnabled` | false | On/Off |
| `longBreakIntervalCycles` | 3 | 2–6 |
| `longBreakDurationMinutes` | 5 | 1–15 |
| `breakSuggestionsEnabled` | true | On/Off |

### SessionSnapshotCodec

Encodes/decodes `SessionSnapshot` to/from `String` for `DataStore` storage.

- **Format**: Pipe-delimited v3 string: `3|<active 0/1>|<bootCount>|<screenOffAtMs>|<shortBreakCount>|<lastShortIdeaId>|<lastLongIdeaId>|<body>` (`SessionSnapshotCodec.VERSION = "3"`)
- **Key**: `active_session_snapshot`
- **Version field**: Leading `3`; `decode()` rejects any other version (returns `null`). Null IDs use `-`.

**Body formats** (colon-joined after the seventh `|`):

| Body | State | Fields |
|------|-------|--------|
| `I` | `Idle` | — |
| `W:<remainingSeconds>:<elapsedSeconds>:<totalSeconds>:<pauseReason>:<deadlineTimestampMs>:<remainingAtPauseMs>` | `Working` | As listed |
| `R:<remainingSeconds>:<totalSeconds>:<breakStartedTimestampMs>:<S/L>:<ideaId>` | `RestBreak` | Short (`S`) total `15..60`, long (`L`) total `60..900` |
| `S:<remainingSeconds>:<totalSeconds>:<deadlineTimestampMs>:<S/L>` | `Snoozed` | Pending break type |

---

## State Machine

### State Transition Diagram (Mermaid)

```mermaid
stateDiagram-v2
    [*] --> Idle : App start / Session end
    
    Idle --> Working : start()
    
    Working --> Working : tick (recompute remaining from deadlineTimestampMs − now)
    Working --> RestBreak : remainingSeconds == 0
    Working --> Working : pause(MANUAL) / pause(SCREEN_OFF)
    Working --> Idle : stop()
    
    state WorkingPaused <<choice>>
    Working --> WorkingPaused : pause()
    WorkingPaused --> Working : resume()
    WorkingPaused --> Idle : stop()
    
    RestBreak --> RestBreak : tick (recompute remaining from breakStartedTimestampMs)
    RestBreak --> Working : remainingSeconds == 0 (auto)
    RestBreak --> Snoozed : snooze()
    RestBreak --> Working : completeBreak()
    RestBreak --> Idle : stop()
    
    Snoozed --> RestBreak : deadlineTimestampMs reached
    Snoozed --> Idle : stop()
    
    Idle --> [*] : Process death (snapshot persisted)
```

### State Transition Table

| From State | Trigger | To State | Action |
|------------|---------|----------|--------|
| `Idle` | `start()` | `Working` | Initialize `totalSeconds = workDurationMinutes * 60`, `deadlineTimestampMs = elapsedRealtime() + totalSeconds * 1000` |
| `Working` | Tick (1s) | `Working` | Recompute from deadline: `remainingSeconds = ceil((deadlineTimestampMs − now) / 1000)`, `elapsedSeconds = totalSeconds − remainingSeconds` |
| `Working` | `remainingSeconds == 0` | `RestBreak` | Due type by `longBreaksEnabled && shortBreakCount + 1 >= interval`; `totalSeconds` = matching duration; selects `ideaId`; `breakStartedTimestampMs = now` (elapsedRealtime) |
| `Working` | `pause(MANUAL)` | `Working` (paused) | `pauseReason = MANUAL`, `remainingAtPauseMs = deadlineTimestampMs − now` (a duration, ≥ 0) |
| `Working` | `pause(SCREEN_OFF)` | `Working` (paused) | `pauseReason = SCREEN_OFF`, `remainingAtPauseMs = deadlineTimestampMs − now`, `screenOffAtMs = now` (elapsedRealtime) |
| `Working` (paused) | `resume()` | `Working` | `pauseReason = NONE`, recalculate `deadlineTimestampMs = now + remainingAtPauseMs` |
| `Working` | `stop()` | `Idle` | Clear snapshot, `isSessionActive = false` |
| `Working` | `triggerBreak()` | `RestBreak` | Long due when `longBreaksEnabled && shortBreakCount + 1 >= interval`; new break selects `ideaId` from short/long catalog |
| `RestBreak` | Tick (1s) | `RestBreak` | Recompute: `remainingSeconds = totalSeconds − ((now − breakStartedTimestampMs) / 1000)` |
| `RestBreak` | `remainingSeconds == 0` | `Working` | Long resets counter to 0; short increments counter (clamped to `interval - 1`); new work cycle |
| `RestBreak` | `snooze()` | `Snoozed` | `remainingSeconds = totalSeconds = snoozeMinutes * 60`, `deadlineTimestampMs = now + snoozeMinutes * 60 * 1000`, `kind = current.kind` (snooze is allowed from any active state, no state gate beyond session-active) |
| `RestBreak` | `completeBreak()` | `Working` | Immediate next work cycle (fresh `Working`; `SCREEN_OFF`-paused if the screen is currently off) |
| `RestBreak` | `stop()` | `Idle` | Clear snapshot |
| `Snoozed` | `deadlineTimestampMs reached` | `RestBreak` | Fresh break via `triggerBreak()` keeping `Snoozed.kind` (downgraded to `SHORT` if long breaks disabled); duration comes from `BreakPlanFactory` for the matching kind, not the snooze total |
| `Snoozed` | `stop()` | `Idle` | Clear snapshot |

### Pseudocode: Core Transition Logic

```kotlin
fun TimerStateMachine.transition(
    current: TimerStatus,
    event: TimerEvent,
    rules: TimerRules
): TimerStatus = when (current) {
    is Idle -> when (event) {
        is StartSession -> Working(
            remainingSeconds = rules.workTotalSeconds,
            elapsedSeconds = 0,
            totalSeconds = rules.workTotalSeconds,
            pauseReason = PauseReason.NONE,
            deadlineTimestampMs = SystemClock.elapsedRealtime() + rules.workTotalSeconds * 1000L,
            remainingAtPauseMs = 0L
        )
        else -> current
    }
    is Working -> when (event) {
        is Tick -> {
            val remainingMs = current.deadlineTimestampMs - now // now = SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) {
                // triggerBreak(): kind from LongBreakPolicy.isDue + break plan from BreakPlanFactory
                val kind = if (LongBreakPolicy.isDue(rules, shortBreakCount)) BreakKind.LONG else BreakKind.SHORT
                val plan = BreakPlanFactory.plan(kind, rules, if (kind.isLong) ideaDeck.nextLong() else ideaDeck.nextShort())
                RestBreak(
                    remainingSeconds = plan.durationSeconds,
                    totalSeconds = plan.durationSeconds,
                    breakStartedTimestampMs = now,
                    kind = plan.kind,
                    ideaId = plan.ideaId
                )
            } else {
                current.copy(
                    remainingSeconds = ceilSeconds(remainingMs),
                    elapsedSeconds = (current.totalSeconds - ceilSeconds(remainingMs)).coerceAtLeast(0)
                )
            }
        }
        is Pause -> current.copy(
            pauseReason = event.reason,
            remainingAtPauseMs = (current.deadlineTimestampMs - now).coerceAtLeast(0L) // duration, not a timestamp
        )
        is Resume -> current.copy(
            pauseReason = PauseReason.NONE,
            deadlineTimestampMs = now + current.remainingAtPauseMs.coerceAtLeast(0L)
        )
        is Stop -> Idle
        else -> current
    }
    is RestBreak -> when (event) {
        is Tick -> {
            val elapsedSec = ((now - current.breakStartedTimestampMs) / 1000L).toInt()
            val newRemaining = (current.totalSeconds - elapsedSec).coerceAtLeast(0)
            if (newRemaining <= 0) {
                Working( // completeBreak(): fresh cycle (SCREEN_OFF-paused if screen currently off)
                    remainingSeconds = rules.workTotalSeconds,
                    elapsedSeconds = 0,
                    totalSeconds = rules.workTotalSeconds,
                    pauseReason = PauseReason.NONE, // ENGINE: SCREEN_OFF when screenOffAtMs != 0
                    deadlineTimestampMs = now + rules.workTotalSeconds * 1000L,
                    remainingAtPauseMs = 0L
                )
            } else {
                current.copy(remainingSeconds = newRemaining)
            }
        }
        is Snooze -> Snoozed(
            remainingSeconds = rules.snoozeMinutes * 60,
            totalSeconds = rules.snoozeMinutes * 60,
            deadlineTimestampMs = now + rules.snoozeMinutes * 60 * 1000L,
            kind = current.kind
        )
        is CompleteBreak -> Working(/* new cycle; SCREEN_OFF-paused if screen off */)
        is Stop -> Idle
        else -> current
    }
    is Snoozed -> when (event) {
        is SnoozeExpired -> {
            // triggerBreak(): fresh break of the pending kind, downgraded when long breaks are off
            val kind = LongBreakPolicy.pendingKind(current.kind, rules, dueFromWorking = false)
            val plan = BreakPlanFactory.plan(kind, rules, if (kind.isLong) ideaDeck.nextLong() else ideaDeck.nextShort())
            RestBreak(
                remainingSeconds = plan.durationSeconds,
                totalSeconds = plan.durationSeconds,
                breakStartedTimestampMs = now,
                kind = plan.kind,
                ideaId = plan.ideaId
            )
        }
        is Stop -> Idle
        else -> current
    }
}
```

---

## Invariants & Constraints

### TimerStatus Invariants

1. **Non-negative time**: `remainingSeconds >= 0`, `elapsedSeconds >= 0`, `totalSeconds > 0`
2. **Progress bound**: `elapsedSeconds + remainingSeconds == totalSeconds` (when not paused)
3. **Pause consistency**: If `pauseReason != NONE`, then `remainingAtPauseMs >= 0` (pausing exactly at the deadline yields 0) and `deadlineTimestampMs` is stale
4. **Deadline monotonicity**: All timestamps are `SystemClock.elapsedRealtime()` ms (never wall-clock); `deadlineTimestampMs >= elapsedRealtime()` while running (`pauseReason == NONE`). On load, a running (`NONE`) deadline more than `totalSeconds` ahead of `now` rejects the snapshot (exact bound, no grace); a paused deadline is stale/ignored and unchecked
5. **Break timestamp validity**: `RestBreak.breakStartedTimestampMs <= elapsedRealtime()` (load rejects a start in the future, exact bound, no grace)

### SessionSnapshot Invariants

1. `bootCount` equals `Settings.Global.BOOT_COUNT` at save time (`-1` if unavailable); a mismatch on load discards the snapshot, and a current boot count of `-1` (unavailable) never restores any snapshot
2. `isSessionActive == true` iff `status != Idle`
3. `screenOffAtMs` is `0` when the screen is on, otherwise the `elapsedRealtime` at screen-off; a future value on load discards the snapshot

### UserPreferences Constraints

| Field | Constraint |
|-------|------------|
| `workDurationMinutes` | `10..30` |
| `restDurationSeconds` | `15..60` |
| `naturalBreakMinutes` | `2..15` |
| `snoozeMinutes` | `1..10` |
| `enforcementMode` | Plain enum (`EnforcementMode`); an unrecognized stored string falls back to `BLOCKER_OVERLAY` on read |
| `appTheme` | Plain enum (`AppThemeMode`); an unrecognized stored string falls back to `OLED_BLACK` on read |

### Cross-Entity Invariants

1. `SessionSnapshot.status.totalSeconds` must equal corresponding preference (`workDurationMinutes * 60`, `restDurationSeconds`, or `longBreakDurationMinutes * 60` for long breaks) at transition time
2. `UserPreferences` changes apply **immediately**: `updatePreferences()` re-anchors the current `Working` cycle and the active `RestBreak` using only the matching break duration (short vs long); disabling long breaks converts a snoozed long break to short, while an active long break finishes as long; counter normalizes to `0` when disabled or `0..interval-1` when enabled
3. `strictMode` gates break-skip completion (hold-to-skip) independently of `enforcementMode`, which only selects overlay vs notification-only delivery

---

## Serialization

### SessionSnapshot → DataStore (pipe format v3)

```
3|1|3|0|2|distance_farthest|-|W:1140:60:1200:NONE:123456789:0
```

Header fields: version (`3`), active flag (`1`/`0`), `bootCount`, `screenOffAtMs`, `shortBreakCount`, `lastShortIdeaId`, `lastLongIdeaId`. The body is one of `I`, `W:...`, `R:...`, or `S:...` (see SessionSnapshotCodec above).

### UserPreferences → DataStore (Preferences Proto)

Stored as typed `Preferences` keys:

| Key | Type | Example |
|-----|------|---------|
| `work_duration_minutes` | `Int` | `20` |
| `rest_duration_seconds` | `Int` | `20` |
| `natural_break_minutes` | `Int` | `5` |
| `snooze_minutes` | `Int` | `5` |
| `enforcement_mode` | `String` | `"BLOCKER_OVERLAY"` |
| `strict_mode` | `Boolean` | `false` |
| `sound_enabled` | `Boolean` | `true` |
| `vibration_intensity` | `String` | `"MEDIUM"` (legacy `vibration_enabled` retained for compatibility) |
| `app_theme` | `String` | `"OLED_BLACK"` |
| `start_on_boot` | `Boolean` | `false` |
| `long_breaks_enabled` | `Boolean` | `false` |
| `long_break_interval_cycles` | `Int` | `3` |
| `long_break_duration_minutes` | `Int` | `5` |
| `break_suggestions_enabled` | `Boolean` | `true` |

### Encoding Details

- **SessionSnapshot**: Plain pipe/colon-delimited UTF-8 string (codec v3), single-line
- **UserPreferences**: AndroidX DataStore `Preferences` (proto-backed), atomic per-key
- **No binary blobs**: All data human-readable for debugging

---

## Migration & Versioning Strategy

### Schema Versioning

- Leading version field in the pipe format (`SessionSnapshotCodec.VERSION = "3"`)
- `UserPreferences` uses per-key migration (no single version)

### Migration Rules

- No migration: payloads whose version is not `3`, whose field count is not eight, or whose fields do not parse decode to `null` and are discarded (fresh start). There is no v1/v2 migration.
- Range validation (in addition to parsing): `bootCount < -1`, `screenOffAtMs < 0`, `shortBreakCount !in 0..5` → discard; Working totals `1..1800`; RestBreak short `15..60` and long `60..900`; Snoozed `1..600`; `remaining > total`, `elapsed > total`, or `remainingAtPauseMs > total * 1000` → discard; negative deadline/start/remaining → discard; IDs must match `[a-z0-9_]{1,40}`; exact per-state field counts (`I`=1, `W`=7, `R`=6, `S`=5). See `SessionSnapshotCodec.decode()`.

### Migration Implementation

`decode()` guards on the version before parsing the body:

```kotlin
val parts = raw.split("|")
if (parts.size != 8 || parts[0] != VERSION) return null // VERSION = "3"
```

### Boot Count Migration

- `bootCount` is `Settings.Global.BOOT_COUNT` at save time (`-1` if unavailable); the app does not increment it
- A mismatch with the current boot count on load discards the snapshot; a **current** boot count of `-1` (unavailable) discards everything — nothing ever restores (fail-safe, no heuristic fallback)
- No migration needed

### Backward Compatibility Guarantees

1. **Unknown versions rejected**: Any version other than `3` decodes to `null` → discard
2. **Corrupt payloads rejected**: Unparsable fields decode to `null` → discard
3. **Preference keys**: Never rename; add new keys with defaults

### Rollback Safety

- Old app version reading new schema: version mismatch → snapshot discarded, fresh start
- New app version reading old schema: version other than `3` → snapshot discarded, fresh start
- Corrupted DataStore: decode returns `null` → clean start

---

## Summary

| Artifact | Storage | Format | Versioning |
|----------|---------|--------|------------|
| `SessionSnapshot` | DataStore (String key) | Pipe-delimited v3 (`3\|<active>\|<bootCount>\|<screenOffAtMs>\|<shortCount>\|<lastShort>\|<lastLong>\|<body>`) | Leading `3`; other versions discarded |
| `UserPreferences` | DataStore (Preferences) | Proto per-key | Per-key defaults |

All transitions deterministic, time-sourced from `SystemClock.elapsedRealtime()`, and survive process death via atomic DataStore writes.