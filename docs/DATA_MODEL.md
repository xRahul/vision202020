# Data Model & State Transitions

## Entity Definitions

### TimerStatus (Sealed Interface)

Represents the current state of the 20-20-20 timer. Four concrete states:

| State | Fields | Description |
|-------|--------|-------------|
| `Idle` | — | Timer not running; no session active |
| `Working` | `remainingSeconds: Int`, `elapsedSeconds: Int`, `totalSeconds: Int`, `pauseReason: PauseReason`, `deadlineTimestampMs: Long`, `remainingAtPauseMs: Long` | Active work period counting down |
| `RestBreak` | `remainingSeconds: Int`, `totalSeconds: Int`, `breakStartedTimestampMs: Long` | 20-second rest break counting down |
| `Snoozed` | `remainingSeconds: Int`, `totalSeconds: Int`, `deadlineTimestampMs: Long` | Break deferred; will resume after snooze duration |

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
    val screenOffAtMs: Long
)
```

| Field | Type | Purpose |
|-------|------|---------|
| `status` | `TimerStatus` | Current timer state |
| `isSessionActive` | `Boolean` | True if a 20-20-20 session is in progress |
| `bootCount` | `Int` | `Settings.Global.BOOT_COUNT` at save time (`-1` if unavailable); scopes the snapshot to one boot |
| `screenOffAtMs` | `Long` | `elapsedRealtime` at screen-off (`0` = screen on); used for auto-resume logic |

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
    val vibrationEnabled: Boolean = true,
    val appTheme: AppThemeMode = AppThemeMode.OLED_BLACK,
    val startOnBoot: Boolean = false
)
```

| Field | Default | Range / Values |
|-------|---------|----------------|
| `workDurationMinutes` | 20 | 10–30 |
| `restDurationSeconds` | 20 | 15–60 |
| `naturalBreakMinutes` | 5 | 2–15 |
| `snoozeMinutes` | 5 | 1–10 |
| `enforcementMode` | BLOCKER_OVERLAY | `BLOCKER_OVERLAY`, `NOTIFICATION_ONLY` |
| `strictMode` | false | — |
| `soundEnabled` | true | — |
| `vibrationEnabled` | true | — |
| `appTheme` | OLED_BLACK | `LIGHT`, `DARK`, `OLED_BLACK` |
| `startOnBoot` | false | — |

### SessionSnapshotCodec

Encodes/decodes `SessionSnapshot` to/from `String` for `DataStore` storage.

- **Format**: Pipe-delimited v2 string: `2|<active 0/1>|<bootCount>|<screenOffAtMs>|<body>` (`SessionSnapshotCodec.VERSION = "2"`)
- **Key**: `active_session_snapshot`
- **Version field**: Leading `2`; `decode()` rejects any other version (returns `null`)

**Body formats** (colon-joined after the fourth `|`):

| Body | State | Fields |
|------|-------|--------|
| `I` | `Idle` | — |
| `W:<remainingSeconds>:<elapsedSeconds>:<totalSeconds>:<pauseReason>:<deadlineTimestampMs>:<remainingAtPauseMs>` | `Working` | As listed |
| `R:<remainingSeconds>:<totalSeconds>:<breakStartedTimestampMs>` | `RestBreak` | As listed |
| `S:<remainingSeconds>:<totalSeconds>:<deadlineTimestampMs>` | `Snoozed` | As listed |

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
| `Working` | `remainingSeconds == 0` | `RestBreak` | `totalSeconds = restDurationSeconds`, `breakStartedTimestampMs = now` (elapsedRealtime) |
| `Working` | `pause(MANUAL)` | `Working` (paused) | `pauseReason = MANUAL`, `remainingAtPauseMs = deadlineTimestampMs − now` (a duration, ≥ 0) |
| `Working` | `pause(SCREEN_OFF)` | `Working` (paused) | `pauseReason = SCREEN_OFF`, `remainingAtPauseMs = deadlineTimestampMs − now`, `screenOffAtMs = now` (elapsedRealtime) |
| `Working` (paused) | `resume()` | `Working` | `pauseReason = NONE`, recalculate `deadlineTimestampMs = now + remainingAtPauseMs` |
| `Working` | `stop()` | `Idle` | Clear snapshot, `isSessionActive = false` |
| `RestBreak` | Tick (1s) | `RestBreak` | Recompute: `remainingSeconds = totalSeconds − ((now − breakStartedTimestampMs) / 1000)` |
| `RestBreak` | `remainingSeconds == 0` | `Working` | New work cycle: `totalSeconds = workDurationMinutes * 60` |
| `RestBreak` | `snooze()` | `Snoozed` | `remainingSeconds = totalSeconds = snoozeMinutes * 60`, `deadlineTimestampMs = now + snoozeMinutes * 60 * 1000` (snooze is allowed from any active state, no state gate beyond session-active) |
| `RestBreak` | `completeBreak()` | `Working` | Immediate next work cycle (fresh `Working`; `SCREEN_OFF`-paused if the screen is currently off) |
| `RestBreak` | `stop()` | `Idle` | Clear snapshot |
| `Snoozed` | `deadlineTimestampMs reached` | `RestBreak` | Fresh break via `triggerBreak()`: `remainingSeconds = totalSeconds = restDurationSeconds` (not the snooze total) |
| `Snoozed` | `stop()` | `Idle` | Clear snapshot |

### Pseudocode: Core Transition Logic

```kotlin
fun TimerStateMachine.transition(
    current: TimerStatus,
    event: TimerEvent,
    prefs: UserPreferences
): TimerStatus = when (current) {
    is Idle -> when (event) {
        is StartSession -> Working(
            remainingSeconds = prefs.workDurationMinutes * 60,
            elapsedSeconds = 0,
            totalSeconds = prefs.workDurationMinutes * 60,
            pauseReason = PauseReason.NONE,
            deadlineTimestampMs = SystemClock.elapsedRealtime() + prefs.workDurationMinutes * 60 * 1000L,
            remainingAtPauseMs = 0L
        )
        else -> current
    }
    is Working -> when (event) {
        is Tick -> {
            val remainingMs = current.deadlineTimestampMs - now // now = SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) RestBreak(
                remainingSeconds = prefs.restDurationSeconds,
                totalSeconds = prefs.restDurationSeconds,
                breakStartedTimestampMs = now
            ) else current.copy(
                remainingSeconds = ceilSeconds(remainingMs),
                elapsedSeconds = (current.totalSeconds - ceilSeconds(remainingMs)).coerceAtLeast(0)
            )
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
            if (newRemaining <= 0) Working( // completeBreak(): fresh cycle (SCREEN_OFF-paused if screen currently off)
                remainingSeconds = prefs.workDurationMinutes * 60,
                elapsedSeconds = 0,
                totalSeconds = prefs.workDurationMinutes * 60,
                pauseReason = PauseReason.NONE, // ENGINE: SCREEN_OFF when screenOffAtMs != 0
                deadlineTimestampMs = now + prefs.workDurationMinutes * 60 * 1000L,
                remainingAtPauseMs = 0L
            ) else current.copy(remainingSeconds = newRemaining)
        }
        is Snooze -> Snoozed(
            remainingSeconds = prefs.snoozeMinutes * 60,
            totalSeconds = prefs.snoozeMinutes * 60,
            deadlineTimestampMs = now + prefs.snoozeMinutes * 60 * 1000L
        )
        is CompleteBreak -> Working(/* new cycle; SCREEN_OFF-paused if screen off */)
        is Stop -> Idle
        else -> current
    }
    is Snoozed -> when (event) {
        is SnoozeExpired -> RestBreak( // triggerBreak(): fresh full break
            remainingSeconds = prefs.restDurationSeconds,
            totalSeconds = prefs.restDurationSeconds,
            breakStartedTimestampMs = now
        )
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

1. `SessionSnapshot.status.totalSeconds` must equal corresponding preference (`workDurationMinutes * 60` or `restDurationSeconds`) at transition time
2. `UserPreferences` changes apply **immediately**: `updatePreferences()` re-anchors the current `Working` cycle (a work-duration reduction past the new total triggers a break at once) and the current `RestBreak` (a rest-duration reduction can complete the break at once); applied live by the service
3. `strictMode` gates break-skip completion (hold-to-skip) independently of `enforcementMode`, which only selects overlay vs notification-only delivery

---

## Serialization

### SessionSnapshot → DataStore (pipe format v2)

```
2|1|3|0|W:1140:60:1200:NONE:123456789:0
```

Header fields: version (`2`), active flag (`1`/`0`), `bootCount`, `screenOffAtMs`. The body is one of `I`, `W:...`, `R:...`, or `S:...` (see SessionSnapshotCodec above). Example: an active `Working` snapshot (`remainingSeconds=1140`, `elapsedSeconds=60`, `totalSeconds=1200`, `pauseReason=NONE`) saved at boot count `3` with the screen on (`screenOffAtMs=0`).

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
| `vibration_enabled` | `Boolean` | `true` |
| `app_theme` | `String` | `"OLED_BLACK"` |
| `start_on_boot` | `Boolean` | `false` |

### Encoding Details

- **SessionSnapshot**: Plain pipe/colon-delimited UTF-8 string (codec v2), single-line
- **UserPreferences**: AndroidX DataStore `Preferences` (proto-backed), atomic per-key
- **No binary blobs**: All data human-readable for debugging

---

## Migration & Versioning Strategy

### Schema Versioning

- Leading version field in the pipe format (`SessionSnapshotCodec.VERSION = "2"`)
- `UserPreferences` uses per-key migration (no single version)

### Migration Rules

- No migration: payloads whose version is not `2`, whose field count is not five, or whose fields do not parse decode to `null` and are discarded (fresh start). There is no v1→v2 migration.
- Range validation (in addition to parsing): `bootCount < -1` or `screenOffAtMs < 0` → discard; Working totals must be `1..1800`, RestBreak `1..60`, Snoozed `1..600` (producer maxima from `PreferenceLimits`); `remaining > total`, `elapsed > total`, or `remainingAtPauseMs > total * 1000` → discard; negative deadline/start/remaining fields → discard; exact per-state field counts (`I`=1, `W`=7, `R`/`S`=4). See `SessionSnapshotCodec.decode()`.

### Migration Implementation

`decode()` guards on the version before parsing the body:

```kotlin
val parts = raw.split("|")
if (parts.size != 5 || parts[0] != VERSION) return null // VERSION = "2"
```

### Boot Count Migration

- `bootCount` is `Settings.Global.BOOT_COUNT` at save time (`-1` if unavailable); the app does not increment it
- A mismatch with the current boot count on load discards the snapshot; a **current** boot count of `-1` (unavailable) discards everything — nothing ever restores (fail-safe, no heuristic fallback)
- No migration needed

### Backward Compatibility Guarantees

1. **Unknown versions rejected**: Any version other than `2` decodes to `null` → discard
2. **Corrupt payloads rejected**: Unparsable fields decode to `null` → discard
3. **Preference keys**: Never rename; add new keys with defaults

### Rollback Safety

- Old app version reading new schema: version mismatch → snapshot discarded, fresh start
- New app version reading old schema: version other than `2` → snapshot discarded, fresh start
- Corrupted DataStore: decode returns `null` → clean start

---

## Summary

| Artifact | Storage | Format | Versioning |
|----------|---------|--------|------------|
| `SessionSnapshot` | DataStore (String key) | Pipe-delimited v2 (`2\|<active>\|<bootCount>\|<screenOffAtMs>\|<body>`) | Leading `2`; other versions discarded |
| `UserPreferences` | DataStore (Preferences) | Proto per-key | Per-key defaults |

All transitions deterministic, time-sourced from `SystemClock.elapsedRealtime()`, and survive process death via atomic DataStore writes.