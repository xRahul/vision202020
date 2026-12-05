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
    val screenOffAtMs: Long? = null
)
```

| Field | Type | Purpose |
|-------|------|---------|
| `status` | `TimerStatus` | Current timer state |
| `isSessionActive` | `Boolean` | True if a 20-20-20 session is in progress |
| `bootCount` | `Int` | Incremented on each app start; detects cold start |
| `screenOffAtMs` | `Long?` | Timestamp when screen went off; used for auto-resume logic |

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
| `workDurationMinutes` | 20 | 1–120 |
| `restDurationSeconds` | 20 | 5–300 |
| `naturalBreakMinutes` | 5 | 1–60 |
| `snoozeMinutes` | 5 | 1–60 |
| `enforcementMode` | NOTIFICATION | `NOTIFICATION`, `FULLSCREEN`, `OVERLAY` |
| `strictMode` | false | — |
| `soundEnabled` | true | — |
| `vibrationEnabled` | true | — |
| `appTheme` | SYSTEM | `LIGHT`, `DARK`, `SYSTEM` |
| `startOnBoot` | false | — |

### SessionSnapshotCodec

Encodes/decodes `SessionSnapshot` to/from `String` for `DataStore` storage.

- **Format**: JSON (Kotlinx Serialization)
- **Key**: `session_snapshot`
- **Version field**: `schemaVersion` (Int, current = 1)

```kotlin
@Serializable
data class PersistedSnapshot(
    val schemaVersion: Int = 1,
    val snapshot: SessionSnapshot
)
```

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

1. `bootCount` monotonically increases across app starts
2. `isSessionActive == true` iff `status != Idle`
3. `screenOffAtMs` non-null only when `status` is `Working` with `pauseReason == SCREEN_OFF`

### UserPreferences Constraints

| Field | Constraint |
|-------|------------|
| `workDurationMinutes` | `1..120` |
| `restDurationSeconds` | `5..300` |
| `naturalBreakMinutes` | `1..60` |
| `snoozeMinutes` | `1..60` |
| `enforcementMode` | Enum validity enforced by sealed class |
| `appTheme` | Enum validity enforced by sealed class |

### Cross-Entity Invariants

1. `SessionSnapshot.status.totalSeconds` must equal corresponding preference (`workDurationMinutes * 60` or `restDurationSeconds`) at transition time
2. `UserPreferences` changes apply to **next** cycle, not current running timer
3. `strictMode == true` implies `enforcementMode != NOTIFICATION`

---

## Serialization

### SessionSnapshot → DataStore (JSON)

```json
{
  "schemaVersion": 1,
  "snapshot": {
    "status": {
      "type": "WORKING",
      "remainingSeconds": 1140,
      "elapsedSeconds": 60,
      "totalSeconds": 1200,
      "pauseReason": "NONE",
      "deadlineTimestampMs": 1701234567890,
      "remainingAtPauseMs": 0
    },
    "isSessionActive": true,
    "bootCount": 3,
    "screenOffAtMs": null
  }
}
```

**Status type discriminators**: `IDLE`, `WORKING`, `REST_BREAK`, `SNOOZED`

### UserPreferences → DataStore (Preferences Proto)

Stored as typed `Preferences` keys (not JSON):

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

- **SessionSnapshot**: Kotlinx Serialization JSON, UTF-8, single-line compact
- **UserPreferences**: AndroidX DataStore `Preferences` (proto-backed), atomic per-key
- **No binary blobs**: All data human-readable for debugging

---

## Migration & Versioning Strategy

### Schema Versioning

- `schemaVersion` field in `PersistedSnapshot` (Int, starts at 1)
- Increment on any breaking change to `SessionSnapshot` structure
- `UserPreferences` uses per-key migration (no single version)

### Migration Rules

| From Version | To Version | Action |
|--------------|------------|--------|
| 1 | 2+ | Add `when` branch in `SessionSnapshotCodec.decode()` to handle old JSON shape, map to current data class |

### Migration Implementation

```kotlin
object SessionSnapshotCodec {
    private const val CURRENT_VERSION = 1
    
    fun decode(json: String): SessionSnapshot = try {
        val wrapper = Json.decodeFromString<PersistedSnapshotWrapper>(json)
        when (wrapper.schemaVersion) {
            1 -> wrapper.snapshot
            else -> migrate(wrapper.schemaVersion, wrapper.jsonElement)
        }
    } catch (e: SerializationException) {
        // Corrupt or unknown schema → reset to Idle
        SessionSnapshot(Idle, false, 0, null)
    }
    
    private fun migrate(fromVersion: Int, element: JsonElement): SessionSnapshot {
        // Future: transform old structure to current
        return SessionSnapshot(Idle, false, 0, null)
    }
    
    fun encode(snapshot: SessionSnapshot): String = Json.encodeToString(
        PersistedSnapshot(CURRENT_VERSION, snapshot)
    )
}
```

### Boot Count Migration

- `bootCount` increments on **every** app start (cold or warm)
- Used to detect first launch after update → trigger preference re-validation
- No migration needed; monotonic counter survives schema changes

### Backward Compatibility Guarantees

1. **Additive fields only**: New fields in `SessionSnapshot` must have defaults
2. **No field removal**: Deprecated fields kept, ignored at read time
3. **Enum extensibility**: Unknown enum values → fall back to safe default (`NONE`, `NOTIFICATION`, `SYSTEM`)
4. **Preference keys**: Never rename; add new keys with defaults

### Rollback Safety

- Old app version reading new schema: `schemaVersion` mismatch → safe reset to `Idle`
- New app version reading old schema: `when` branch handles known versions → graceful upgrade
- Corrupted DataStore: `SerializationException` caught → clean `Idle` state

---

## Summary

| Artifact | Storage | Format | Versioning |
|----------|---------|--------|------------|
| `SessionSnapshot` | DataStore (String key) | JSON (Kotlinx) | `schemaVersion` in wrapper |
| `UserPreferences` | DataStore (Preferences) | Proto per-key | Per-key defaults |

All transitions deterministic, time-sourced from `System.currentTimeMillis()`, and survive process death via atomic DataStore writes.