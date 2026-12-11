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
    val enforcementMode: EnforcementMode = EnforcementMode.NOTIFICATION,
    val strictMode: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val appTheme: AppTheme = AppTheme.SYSTEM,
    val startOnBoot: Boolean = false
)
```

| Field | Default | Range / Values |
|-------|---------|----------------|
| `workDurationMinutes` | 20 | 10–30 |
| `restDurationSeconds` | 20 | 15–60 |
| `naturalBreakMinutes` | 5 | 2–15 |
| `snoozeMinutes` | 5 | 1–10 |
| `enforcementMode` | NOTIFICATION | `NOTIFICATION`, `FULLSCREEN`, `OVERLAY` |
| `strictMode` | false | — |
| `soundEnabled` | true | — |
| `vibrationEnabled` | true | — |
| `appTheme` | SYSTEM | `LIGHT`, `DARK`, `SYSTEM` |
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
    
    Idle --> Working : startSession()
    Idle --> Idle : startOnBoot = true (auto)
    
    Working --> Working : tick (remainingSeconds--)
    Working --> RestBreak : remainingSeconds == 0
    Working --> Working : pause(MANUAL) / pause(SCREEN_OFF)
    Working --> Idle : cancelSession()
    
    state WorkingPaused <<choice>>
    Working --> WorkingPaused : pause()
    WorkingPaused --> Working : resume()
    WorkingPaused --> Idle : cancelSession()
    
    RestBreak --> RestBreak : tick (remainingSeconds--)
    RestBreak --> Working : remainingSeconds == 0 (auto)
    RestBreak --> Snoozed : snooze()
    RestBreak --> Idle : skipBreak() / cancelSession()
    
    Snoozed --> RestBreak : deadlineTimestampMs reached
    Snoozed --> Idle : cancelSession()
    
    Idle --> [*] : Process death (snapshot persisted)
```

### State Transition Table

| From State | Trigger | To State | Action |
|------------|---------|----------|--------|
| `Idle` | `startSession()` | `Working` | Initialize `totalSeconds = workDurationMinutes * 60`, `deadlineTimestampMs = now + totalSeconds * 1000` |
| `Working` | Tick (1s) | `Working` | `remainingSeconds--`, `elapsedSeconds++` |
| `Working` | `remainingSeconds == 0` | `RestBreak` | `totalSeconds = restDurationSeconds`, `breakStartedTimestampMs = now` |
| `Working` | `pause(MANUAL)` | `Working` (paused) | `pauseReason = MANUAL`, `remainingAtPauseMs = now` |
| `Working` | `pause(SCREEN_OFF)` | `Working` (paused) | `pauseReason = SCREEN_OFF`, `remainingAtPauseMs = now`, `screenOffAtMs = now` |
| `Working` (paused) | `resume()` | `Working` | `pauseReason = NONE`, recalculate `deadlineTimestampMs = now + remainingSeconds * 1000` |
| `Working` | `cancelSession()` | `Idle` | Clear snapshot, `isSessionActive = false` |
| `RestBreak` | Tick (1s) | `RestBreak` | `remainingSeconds--` |
| `RestBreak` | `remainingSeconds == 0` | `Working` | New work cycle: `totalSeconds = workDurationMinutes * 60` |
| `RestBreak` | `snooze()` | `Snoozed` | `deadlineTimestampMs = now + snoozeMinutes * 60 * 1000` |
| `RestBreak` | `skipBreak()` | `Working` | Immediate next work cycle |
| `RestBreak` | `cancelSession()` | `Idle` | Clear snapshot |
| `Snoozed` | `deadlineTimestampMs reached` | `RestBreak` | Resume break with original `totalSeconds` |
| `Snoozed` | `cancelSession()` | `Idle` | Clear snapshot |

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
            deadlineTimestampMs = System.currentTimeMillis() + prefs.workDurationMinutes * 60 * 1000L,
            remainingAtPauseMs = 0L
        )
        else -> current
    }
    is Working -> when (event) {
        is Tick -> if (current.remainingSeconds > 0) current.copy(
            remainingSeconds = current.remainingSeconds - 1,
            elapsedSeconds = current.elapsedSeconds + 1
        ) else RestBreak(
            remainingSeconds = prefs.restDurationSeconds,
            totalSeconds = prefs.restDurationSeconds,
            breakStartedTimestampMs = System.currentTimeMillis()
        )
        is Pause -> current.copy(
            pauseReason = event.reason,
            remainingAtPauseMs = System.currentTimeMillis()
        )
        is Resume -> current.copy(
            pauseReason = PauseReason.NONE,
            deadlineTimestampMs = System.currentTimeMillis() + current.remainingSeconds * 1000L
        )
        is CancelSession -> Idle
        else -> current
    }
    is RestBreak -> when (event) {
        is Tick -> if (current.remainingSeconds > 0) current.copy(
            remainingSeconds = current.remainingSeconds - 1
        ) else Working(
            remainingSeconds = prefs.workDurationMinutes * 60,
            elapsedSeconds = 0,
            totalSeconds = prefs.workDurationMinutes * 60,
            pauseReason = PauseReason.NONE,
            deadlineTimestampMs = System.currentTimeMillis() + prefs.workDurationMinutes * 60 * 1000L,
            remainingAtPauseMs = 0L
        )
        is Snooze -> Snoozed(
            remainingSeconds = current.totalSeconds,
            totalSeconds = current.totalSeconds,
            deadlineTimestampMs = System.currentTimeMillis() + prefs.snoozeMinutes * 60 * 1000L
        )
        is SkipBreak -> Working(/* new cycle */)
        is CancelSession -> Idle
        else -> current
    }
    is Snoozed -> when (event) {
        is SnoozeExpired -> RestBreak(
            remainingSeconds = current.totalSeconds,
            totalSeconds = current.totalSeconds,
            breakStartedTimestampMs = System.currentTimeMillis()
        )
        is CancelSession -> Idle
        else -> current
    }
}
```

---

## Invariants & Constraints

### TimerStatus Invariants

1. **Non-negative time**: `remainingSeconds >= 0`, `elapsedSeconds >= 0`, `totalSeconds > 0`
2. **Progress bound**: `elapsedSeconds + remainingSeconds == totalSeconds` (when not paused)
3. **Pause consistency**: If `pauseReason != NONE`, then `remainingAtPauseMs > 0` and `deadlineTimestampMs` is stale
4. **Deadline monotonicity**: `deadlineTimestampMs >= System.currentTimeMillis()` when `pauseReason == NONE`
5. **Break timestamp validity**: `RestBreak.breakStartedTimestampMs <= System.currentTimeMillis()`

### SessionSnapshot Invariants

1. `bootCount` equals `Settings.Global.BOOT_COUNT` at save time (`-1` if unavailable); a mismatch on load discards the snapshot
2. `isSessionActive == true` iff `status != Idle`
3. `screenOffAtMs` is `0` when the screen is on, otherwise the `elapsedRealtime` at screen-off; a future value on load discards the snapshot

### UserPreferences Constraints

| Field | Constraint |
|-------|------------|
| `workDurationMinutes` | `10..30` |
| `restDurationSeconds` | `15..60` |
| `naturalBreakMinutes` | `2..15` |
| `snoozeMinutes` | `1..10` |
| `enforcementMode` | Enum validity enforced by sealed class |
| `appTheme` | Enum validity enforced by sealed class |

### Cross-Entity Invariants

1. `SessionSnapshot.status.totalSeconds` must equal corresponding preference (`workDurationMinutes * 60` or `restDurationSeconds`) at transition time
2. `UserPreferences` changes apply to **next** cycle, not current running timer
3. `strictMode == true` implies `enforcementMode != NOTIFICATION`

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
| `workDurationMinutes` | `Int` | `20` |
| `restDurationSeconds` | `Int` | `20` |
| `naturalBreakMinutes` | `Int` | `5` |
| `snoozeMinutes` | `Int` | `5` |
| `enforcementMode` | `String` | `"NOTIFICATION"` |
| `strictMode` | `Boolean` | `false` |
| `soundEnabled` | `Boolean` | `true` |
| `vibrationEnabled` | `Boolean` | `true` |
| `appTheme` | `String` | `"SYSTEM"` |
| `startOnBoot` | `Boolean` | `false` |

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

### Migration Implementation

`decode()` guards on the version before parsing the body:

```kotlin
val parts = raw.split("|")
if (parts.size != 5 || parts[0] != VERSION) return null // VERSION = "2"
```

### Boot Count Migration

- `bootCount` is `Settings.Global.BOOT_COUNT` at save time (`-1` if unavailable); the app does not increment it
- A mismatch with the current boot count on load discards the snapshot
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

All transitions deterministic, time-sourced from `System.currentTimeMillis()`, and survive process death via atomic DataStore writes.