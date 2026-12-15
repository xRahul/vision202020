# Vision 20-20-20 — Technical Design Document

## 1. Architecture Overview

Vision 20-20-20 is a **foreground-service-driven interval timer** for the 20-20-20 eye-strain prevention rule: every 20 minutes of screen work, look 20 feet away for 20 seconds. The app has **no INTERNET permission** by design; updates come from external channels (F-Droid, IzzyOnDroid, Obtainium, GitHub Releases RSS).

### 1.1 Layer Structure

```
UI (Compose) → ViewModels → StateHolder (StateFlow) ← Service (foreground)
                    ↓
             Preferences (DataStore) ←→ Session (DataStore, per-boot)
                    ↓
             Engine (deadline-based, testable) ← Overlay / Notification / Tile / Widget
```

| Layer | Location | Responsibility |
|-------|----------|----------------|
| **Engine** | `domain/VisionTimerEngine.kt` | Deadline-based state machine; uses `android.os.SystemClock` via injectable `timeProvider` (default `SystemClock.elapsedRealtime()`) — not Android-free |
| **StateStore** | `domain/TimerStateStore.kt` (+ `TimerStateStoreImpl.kt`), exposed via `VisionTimerService` companion | `StateFlow<TimerStatus>` bridge UI↔Service (single writer: the service) |
| **Service** | `service/VisionTimerService.kt` | Foreground service, lifecycle, screen receiver, notifications, overlay, widget updates |
| **Preferences** | `data/PreferencesRepository.kt` | DataStore-backed user settings, clamped to `PreferenceLimits` |
| **Session** | `data/SessionStore.kt` | Per-boot snapshot persistence, clock-restart detection |
| **UI** | `ui/main/`, `ui/breakui/`, `ui/settings/` | Compose screens, ViewModel, permission gating |
| **Overlay** | `overlay/OverlayManager.kt` | SYSTEM_ALERT_WINDOW break blocker (strict mode) |
| **Tile/Widget** | `tile/VisionTileService.kt`, `widget/VisionGlanceWidget.kt` | Quick Settings tile + Glance widget |
| **Notifications** | `service/NotificationHelper.kt` | Timer ticker (low) + break alert (high, full-screen) |

### 1.2 Key Invariants

- **Deadline-based timing**: Every running state stores an absolute `elapsedRealtime()` deadline. Missed ticks (Doze, jank, process death) cannot stretch a session.
- **Monotonic clock only**: `SystemClock.elapsedRealtime()` everywhere. Wall-clock changes (NTP, manual, TZ) never move a deadline.
- **Per-boot session persistence**: `SessionStore` saves snapshots keyed by `BootCount`. On load it discards snapshots on boot-count mismatch (a current boot count of `-1` never restores anything), on a future `screenOffAtMs`, or on implausible future anchors (exact bounds, no grace: running (`pauseReason == NONE`) Working/Snoozed deadline more than one `totalSeconds` ahead of now; `RestBreak` start in the future) (`data/SessionStore.kt`).
- **Single source of truth for sound/vibration**: `SoundAlertHelper` drives sound/vibration directly (`ToneGenerator(STREAM_ALARM)` + `Vibrator`, gated by the prefs passed to `playBreakStarted`/`playBreakEnded`); notification channels stay silent (break channel: `setSound(null, null)` + `enableVibration(false)`), and the break notification builder only calls `setSilent(!soundEnabled)`.
- **Strict mode enforcement**: In strict mode, break skip requires a 2 s hold on the break screen (overlay or `BreakActivity`); in non-strict mode the skip button is a plain tap. Notification actions never skip in strict mode.

---

## 2. Domain Model

### 2.1 TimerStatus (sealed interface)

```kotlin
sealed interface TimerStatus {
    data object Idle : TimerStatus
    data class Working(
        val remainingSeconds: Int,
        val elapsedSeconds: Int,
        val totalSeconds: Int,
        val pauseReason: PauseReason = PauseReason.NONE,
        val deadlineTimestampMs: Long = 0L,
        val remainingAtPauseMs: Long = 0L
    ) : TimerStatus {
        val isScreenPaused: Boolean get() = pauseReason != PauseReason.NONE
    }
    data class RestBreak(
        val remainingSeconds: Int,
        val totalSeconds: Int,
        val breakStartedTimestampMs: Long,
        val isLongBreak: Boolean = false,
        val ideaId: String? = null
    ) : TimerStatus
    data class Snoozed(
        val remainingSeconds: Int,
        val totalSeconds: Int,
        val deadlineTimestampMs: Long = 0L,
        val isLongBreak: Boolean = false
    ) : TimerStatus
}

enum class PauseReason { NONE, MANUAL, SCREEN_OFF }
```

**Transition rules** (enforced in `VisionTimerEngine`):

| From → To | Trigger |
|-----------|---------|
| `Idle → Working` | `start()`, `restore(snapshot)` (installs any snapshot status; the service gates on `isResumable`), `onScreenOn()` (idle) |
| `Working → Working(paused)` | `pause()` (MANUAL), `onScreenOff()` (SCREEN_OFF) |
| `Working(paused) → Working` | `resume()` (MANUAL), `onScreenOn()` (SCREEN_OFF, under threshold) |
| `Working → RestBreak` | `tickSecond()` deadline hit, `triggerBreak()`, `updatePreferences()` reduction |
| `RestBreak → Working` | `completeBreak()`, `onScreenOn()` after natural-break threshold (snoozed) |
| `Working/RestBreak/Snoozed → Snoozed` | `snooze()` |
| `Snoozed → RestBreak` | `tickSecond()` deadline hit |
| `Any → Idle` | `stop()` |

### 2.2 SessionSnapshot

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

Persisted to separate DataStore (`vision_session`) so session saves never re-emit user preferences.

### 2.3 UserPreferences

```kotlin
data class UserPreferences(
    val workDurationMinutes: Int = 20,      // 10..30
    val restDurationSeconds: Int = 20,      // 15..60
    val naturalBreakMinutes: Int = 5,       // 2..15
    val snoozeMinutes: Int = 5,             // 1..10
    val enforcementMode: EnforcementMode = BLOCKER_OVERLAY,
    val strictMode: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val appTheme: AppThemeMode = OLED_BLACK,
    val startOnBoot: Boolean = false,
    val longBreaksEnabled: Boolean = false,      // off by default
    val longBreakIntervalCycles: Int = 3,        // 2..6
    val longBreakDurationMinutes: Int = 5,       // 1..15
    val breakSuggestionsEnabled: Boolean = true
)
```

Clamped at read **and** write via `PreferenceLimits`.

---

## 3. Core Flows

### 3.1 Timer Engine (`VisionTimerEngine`)

- **Constructor**: `UserPreferences` + `timeProvider: () → Long` + injectable `BreakIdeaPicker` (tests).
- **Public API**: `start()`, `pause()`, `resume()`, `reset()`, `stop()`, `triggerBreak()`, `completeBreak()`, `snooze()`, `onScreenOff()`, `onScreenOn()`, `updatePreferences()`, `restore(snapshot)`, `tickSecond()`.
- **Tick contract**: Called once per second by `VisionTimerService` ticker coroutine. Translates deadline → display values. No state change if values unchanged.
- **Natural break**: If screen off ≥ `naturalBreakMinutes` (default 5), the work accumulator resets and a fresh `Working` cycle starts. Manual pause (`PauseReason.MANUAL`) is **never** auto-cleared.
- **Long-break scheduling**: disabled by default; when enabled, every `longBreakIntervalCycles` cycle is long (`longBreakDurationMinutes * 60`). Counter resets on long break completion, start/reset/stop, and natural breaks; snooze preserves pending type; disabling converts snoozed long to short while an active long break finishes as long.
- **Break suggestions**: every break picks a stable `ideaId` from short/long catalogs via a shuffle bag (no immediate repeat), even when suggestions are hidden; UI resolves copy from string resources or uses fallback copy.
- **Preference changes mid-session**: `updatePreferences()` re-anchors the current state. Work duration reduction can trigger immediate break. Only the matching active break duration (short vs long) can resize or complete the break; display/action preference changes update the visible overlay/notification.

### 3.2 Foreground Service (`VisionTimerService`)

- **Lifecycle**: Started via `ContextCompat.startForegroundService()` from tile, widget, notification actions, `BootReceiver`, or UI.
- **Actions** (intent `action`): `START`, `RESTORE`, `PAUSE`, `RESUME`, `RESET`, `STOP`, `SNOOZE`, `TRIGGER_BREAK`, `COMPLETE_BREAK`, `TOGGLE`.
- **Ticker**: Coroutine (`serviceScope`) firing `engine.tickSecond()` every 1000 ms via `delay(1000)`. The timer notification is rebuilt only when its key (including `remainingSeconds`) changes (~1 s while running); widget `updateAll` is throttled to 5 s.
- **Screen receiver**: `ScreenStateReceiver` → `engine.onScreenOff/On()`.
- **Overlay**: `OverlayManager.showBreakOverlay()` on break start (if `enforcementMode == BLOCKER_OVERLAY`, overlay permission granted, **and the keyguard is not locked** — while locked, the full-screen break notification delivers the break instead).
- **Notifications**: `NotificationHelper.buildTimerNotification()` (ongoing, low importance) + `buildBreakAlertNotification()` (high, full-screen intent to `BreakActivity`).
- **Widget updates**: `VisionGlanceWidget.updateAll()` throttled to 5 s.
- **Restoration**: Runs in `onCreate` (`restoreSessionIfNeeded()`), not via the `RESTORE` action (`ACTION_RESTORE -> Unit` on a live service): loads `SessionSnapshot` from `SessionStore`, validates boot count + clock-restart/future-anchor checks, feeds to `engine.restore()`. If no valid snapshot and no pending command, the service `stopSelf()`s — it never starts a fresh `Working` session on restore failure (fresh start only via `ACTION_START`).

### 3.3 Overlay Manager (`OverlayManager`)

- **Window type**: Always `TYPE_APPLICATION_OVERLAY`, flags `FLAG_LAYOUT_IN_SCREEN | FLAG_KEEP_SCREEN_ON` (no fallback type).
- **Content**: ComposeView rendering `BreakScreenContent` with its own `LifecycleOwner` + `SavedStateRegistryOwner`.
- **Strict mode**: Skip button becomes hold-to-confirm (≥ 2 s, `HOLD_TO_SKIP_MS = 2000L`); in non-strict mode skip is a plain tap. Snooze always available.
- **Configuration changes**: `onConfigurationChanged()` calls `updateViewLayout()`.

### 3.4 Break Activity (`BreakActivity`)

- **Launch**: Full-screen intent from break notification (`BreakLauncher.pendingIntent()`).
- **Lock screen**: `showWhenLocked=true`, `turnScreenOn=true`, `FLAG_KEEP_SCREEN_ON`.
- **Back handling**: Always swallowed; skip requires the visible control (strict: 2 s hold; non-strict: plain tap).
- **Cold-start guard**: 2 s delay; if no `RestBreak` observed, `finish()` (prevents stale alert screen on cold boot).
- **Skip gate**: `canSkip(preferencesLoaded)` — skip ignored until DataStore emits (defaults are strict: `UserPreferences(strictMode = true)` until loaded, so cold start must not authorize a skip).

### 3.5 Quick Settings Tile (`VisionTileService`)

- **States**: `ACTIVE` (session running), `INACTIVE` (idle).
- **Tap**: `VisionTimerService.toggle()` → service resolves after restore.
- **Long press**: No long-press handling in code (platform default applies).

### 3.6 Glance Widget (`VisionGlanceWidget`)

- **Sizes**: Small (110×70 dp), Large (180×110 dp).
- **Content**: Title (large only), status text (`TimerStatusText.title()`), action button.
- **Button action**: Strict mode + break → opens `BreakActivity`; otherwise `WidgetToggleActionCallback` → `VisionTimerService.toggle()`.
- **Strict mode read**: Initial prefs are read with a 500 ms timeout (`withTimeoutOrNull(500L) { prefsFlow.first() }`), falling back to `UserPreferences(strictMode = true)` on timeout/failure; the composition flow additionally `catch`-emits strict-default prefs on any read failure, so first composition never assumes non-strict. (The repository itself rethrows IO errors; surfaces catch.)

---

## 4. Persistence & Boot Handling

### 4.1 DataStores

| Store | Name | Keys | Scope |
|-------|------|------|-------|
| Preferences | `vision_preferences` | All `UserPreferences` fields | User |
| Session | `vision_session` | `active_session_snapshot` (encoded `SessionSnapshot`) | Per-boot |

### 4.2 Boot Count (`BootCount.kt`)

- `BootCount.kt` (`currentBootCount()`) reads `Settings.Global.BOOT_COUNT`, returning `-1` on failure/unavailable; no counter is stored in `SharedPreferences`. On `BOOT_COMPLETED`, `BootReceiver` clears the saved session on the shared write lane before reading preferences.
- `SessionStore.load()` compares snapshot `bootCount` with current. Mismatch → discard; a current boot count of `-1` (unavailable) discards always — nothing is restored without boot identity.
- Load also discards on a future `screenOffAtMs` and on implausible future anchors (exact bounds, no grace: a running (`pauseReason == NONE`) Working or Snoozed deadline more than `totalSeconds` ahead of `now`, or a `RestBreak` start in the future; a paused Working deadline is stale/ignored and unchecked).

### 4.3 Start-on-Boot

- On both `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`, `BootReceiver` clears the saved snapshot on the write lane first, then reads prefs; only if `preferences.startOnBoot == true` does it call `VisionTimerService.start(context)` (`ACTION_START`, fresh session — the previous session is never restored via boot/update).
- Service `RESTORE` action is a no-op on a live service; restore runs in `onCreate`. If no valid snapshot, the service `stopSelf()`s (never a fresh `Working` start).

---

## 5. Testing Strategy

### 5.1 Unit Tests (`test/`)

- **Engine**: `VisionTimerEngineTest.kt` — fake time source, covers all transitions, natural break, preference changes, snooze, restore edge cases.
- **SessionStore**: `SessionStoreTest.kt` — boot count mismatch, clock restart, far-future deadlines.
- **Preferences**: `PreferencesRepositoryTest.kt` — clamping, defaults, enum fallback.
- **Codec**: `SessionSnapshotCodecTest.kt` — round-trip all `TimerStatus` variants.
- **Overlay**: `OverlayManagerTest.kt` — Robolectric, verifies `canDrawOverlays` gating.

### 5.2 Instrumented Tests (`androidTest/`)

- `ServiceSmokeTest.kt` — service start/stop, notification posted.
- `OverlaySmokeTest.kt` — overlay show/dismiss (requires `SYSTEM_ALERT_WINDOW` grant).
- `WidgetSmokeTest.kt` — widget update via `GlanceAppWidget.updateAll()`.
- `SmokeSupport.kt` — common test helpers.

### 5.3 Coverage

- **Kover** configured in `app/build.gradle.kts`: `verify { rule { minBound(50) } }` on debug variant.
- CI runs `koverXmlReportDebug koverVerifyDebug`.

---

## 6. Build & Release Pipeline

### 6.1 Gradle Configuration

- **compileSdk / targetSdk**: 36
- **minSdk**: 26
- **Java / Kotlin**: 21 / 2.0+
- **Compose BOM**: 2026.05.01 (`gradle/libs.versions.toml`)
- **R8**: Enabled for release (`isMinifyEnabled=true`, `isShrinkResources=true`, `proguard-rules.pro`)
- **Signing**: Release config **only** created when `KEYSTORE_FILE` env/property present. No debug-keystore fallback (CI fails if secrets missing).
- **Version resolution** (`app/build.gradle.kts`):
  1. `-PversionCode` / `-PversionName` (Gradle properties)
  2. `VERSION_CODE` / `VERSION_NAME` (env)
  3. `version.properties` (committed, updated by release workflow)
  4. Git fallback: `rev-list --count HEAD` / `describe --tags`
- **Dependencies**: Maven Central via Google GCS mirror (`https://maven-central.storage-download.googleapis.com/maven2/`) listed **before** `mavenCentral()` in `settings.gradle.kts` (pluginManagement + dependencyResolutionManagement). Robolectric repo URL also pointed at mirror.

### 6.2 CI Workflows

| Workflow | Trigger | Key Steps |
|----------|---------|-----------|
| `ci.yml` | push/PR to main | `spotlessCheck testDebugUnitTest koverXmlReportDebug koverVerifyDebug lintDebug assembleDebug assembleRelease cyclonedxBom` |
| `instrumented.yml` | push/PR (app/gradle changes) | AVD (API 35), `connectedDebugAndroidTest` (retries once) |
| `codeql.yml` | push/PR/schedule | `./gradlew assembleDebug --no-build-cache` (cache hit skips compile → CodeQL fails) |
| `scorecard.yml` | schedule/push/branch protection | OSSF Scorecard action (permissions on job, not workflow) |
| `release.yml` | tag `v*` / workflow_dispatch | Version bump → commit `version.properties` + changelog → F-Droid metadata update → **keystore from secrets** → `assembleDebug assembleRelease lintDebug` → `apksigner verify` + SHA-256 match → CycloneDX BOM → cosign + attestation → push tag + GitHub Release |

#### Required checks

The branch ruleset on `main` requires these check contexts on every PR:

- `Build, Test & Lint` (`ci.yml`)
- `Review dependency changes` (`dependency-review.yml`)
- `OSV-Scanner` (`osv.yml`)
- `Gitleaks` (`gitleaks.yml`)

Deliberately not required:

- `Analyze Kotlin/Java` (CodeQL) — duration: runs ~5 min, and advisory alerts still surface in the Security tab.
- `Emulator smoke tests` (`instrumented.yml`) — duration + flakiness: runs on PRs but must not block merges.

### 6.3 Release Artifacts

- **Universal APK** (no ABI/density splits): only native libs are transitive AndroidX (`libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`) — 4 ABIs, ~73 KB uncompressed. Splits add complexity for negligible gain.
- **SBOM**: CycloneDX BOM (`cyclonedxBom` task).
- **Signing verification**: `apksigner verify --print-certs` matches hardcoded SHA-256 `9ec14141874c3a8f2e3843f52582c311880fe5417eb6f097fdf8515db92f2511`.
- **Provenance**: cosign blob signature + GitHub attestation (in-toto).

### 6.4 F-Droid Metadata

- `metadata/in.rahulja.vision202020.yml` pinned to commit SHA (not tag).
- `scripts/update_fdroid_metadata.py` updates `versionName`, `versionCode`, `commit`, `CurrentVersion`, `CurrentVersionCode`.
- F-Droid builds from `version.properties` (no `-P` overrides).
- **Inclusion policy**: Requires 3 months active development (first commit 2026-11-17 → earliest resubmission 2027-02-17).

---

## 7. Security & Privacy

- **No INTERNET permission**: No network code, no analytics, no crash reporting.
- **No account / auth**: Fully local.
- **Permissions**: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `SYSTEM_ALERT_WINDOW`, `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`, `RECEIVE_BOOT_COMPLETED`, `VIBRATE` (declared in `AndroidManifest.xml`; no `SCHEDULE_EXACT_ALARM`/`USE_EXACT_ALARM`/`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — the battery flow uses the `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` settings intent).
- **DataStore**: Preferences + session only. No PII.
- **Backup**: `allowBackup=true` with `dataExtractionRules` / `backup_rules` (XML).
- **Signing**: Release keystore only in GitHub secrets. CI fails if missing (no self-signed fallback).

---

## 8. Known Constraints & Trade-offs

| Area | Constraint | Rationale |
|------|------------|-----------|
| **compileSdk 36** | AboutLibraries 15.x needs 37 → pinned to 14.2.1 | Renovate pins `<15` |
| **R8** | `proguard-rules.pro` tracked in git, referenced by `app/build.gradle.kts` (`proguardFiles(...)`) | Release builds shrink; ensure rules cover reflection (Glance, DataStore) |
| **Natural break** | Screen-off threshold resets work accumulator | Core 20-20-20 rule: "looking away" = break |
| **Strict mode** | Skip only via 2 s hold-to-confirm on break screen (non-strict: plain tap) | Prevents accidental dismiss |
| **Widget strict mode** | Tap during break opens break screen (not toggle) | Consistent enforcement |
| **F-Droid** | 3-month active dev requirement | Policy, not technical |
| **Maven Central** | GitHub runner IPs rate-limited (HTTP 429) | GCS mirror avoids resolution failures |

---

## 9. Extension Points

| Feature | Location | Notes |
|---------|----------|-------|
| New enforcement mode | `EnforcementMode` enum + `OverlayManager` + `NotificationHelper` | Add `FULLSCREEN_ACTIVITY` etc. |
| Custom break durations | `PreferencesRepository` + `PreferenceLimits` | Already clamped |
| Accessibility service | New module | For stricter enforcement (detect gaze?) |
| Wear OS tile | New module | Share `VisionTimerEngine` logic |
| Localization | `res/values-*/strings.xml` | Currently en-US only |

---

## 10. File Map (Key Files)

```
/home/rahul/projects/vision202020/
├── app/
│   ├── build.gradle.kts                    # Build config, version resolution, signing
│   └── src/main/java/in/rahulja/vision202020/
│       ├── VisionApplication.kt            # App entry, no DI framework
│       ├── crash/CrashLogWriter.kt         # Internal crash log (no network)
│       ├── data/
│       │   ├── TimerPreferences.kt         # UserPreferences, enums, limits
│       │   ├── PreferencesRepository.kt    # DataStore impl
│       │   ├── SessionStore.kt             # Per-boot snapshot persistence
│       │   ├── BootCount.kt                # Boot counter
│       │   └── SessionWriteLane.kt         # Single-writer lane for session saves
│       ├── domain/
│       │   ├── TimerState.kt               # TimerStatus, PauseReason, sessionKey()
│       │   ├── BreakIdeaCatalog.kt         # Stable short/long idea IDs + categories
│       │   ├── BreakIdeaPicker.kt          # Shuffle-bag non-repeat idea picker
│       │   ├── VisionTimerEngine.kt        # Deadline-based state machine
│       │   ├── TimerStateStore.kt          # StateFlow bridge (TimerStateStore / TimerStateStoreImpl)
│       │   └── SessionSnapshot.kt          # Data class + codec
│       ├── overlay/OverlayManager.kt       # SYSTEM_ALERT_WINDOW break overlay
│       ├── service/
│       │   ├── VisionTimerService.kt       # Foreground service, ticker, restore
│       │   ├── NotificationHelper.kt       # Timer + break notifications
│       │   ├── SoundAlertHelper.kt         # ToneGenerator + Vibrator alerts (prefs-gated)
│       │   ├── ScreenStateReceiver.kt      # Screen on/off broadcasts
│       │   ├── BootReceiver.kt             # Boot completed, package replaced
│       │   └── CancellableRunCatching.kt   # Coroutine helpers
│       ├── tile/VisionTileService.kt       # Quick Settings tile
│       ├── widget/
│       │   ├── VisionGlanceWidget.kt       # Glance widget
│       │   └── VisionWidgetReceiver.kt     # AppWidgetProvider
│       ├── ui/
│       │   ├── main/                       # MainActivity, MainViewModel, MainScreen
│       │   ├── breakui/                    # BreakActivity, BreakScreenContent, BreakIdeaText
│       │   ├── settings/SettingsScreen.kt  # All preferences UI
│       │   ├── text/TimerStatusText.kt     # Shared status formatting
│       │   ├── theme/                      # Color, Theme, VisionGlanceColorProviders
│       │   └── components/PermissionGateCard.kt
├── .github/workflows/
│   ├── ci.yml, instrumented.yml, codeql.yml, scorecard.yml, release.yml
├── scripts/update_fdroid_metadata.py       # F-Droid recipe updater
├── metadata/in.rahulja.vision202020.yml    # F-Droid recipe (pinned to commit)
├── version.properties                      # versionCode/versionName (committed)
├── settings.gradle.kts                     # GCS Maven mirror config
└── gradle/libs.versions.toml               # Dependency versions
```