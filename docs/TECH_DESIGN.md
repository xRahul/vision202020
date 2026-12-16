# Vision 20-20-20 — Technical Design Document

## 1. Architecture Overview

Vision 20-20-20 is a **foreground-service-driven interval timer** for the 20-20-20 eye-strain prevention rule: every 20 minutes of screen work, look 20 feet away for 20 seconds. The app has **no INTERNET permission** by design; updates come from external channels (F-Droid, IzzyOnDroid, Obtainium, GitHub Releases RSS).

### 1.1 Layer Structure

```
UI (Compose) → ViewModels / state holders → TimerCommands port ←── Tile / Widget / Notification / Overlay
        │                                          │
        ▼                                          ▼
   TimerPresentation / BreakActionPolicy     VisionTimerService (thin) → TimerSessionController
        │                                          │
        ▼                                          ▼
   domain (pure Kotlin: engine, policies, ideas, snapshot, ports, settings)
        │                                          │
        ├─► data (DataStore adapters: preferences + session codec/store)
        └─► platform (notification, overlay host/status adapter, sound/vibration, keyguard; injected targets)
```

| Layer | Location | Responsibility |
|-------|----------|----------------|
| **Domain** | `domain/` (`timer/`, `policy/`, `ideas/`, `snapshot/`, `settings/`, `session/`, `port/`, `util/`) | Pure Kotlin/coroutines: `VisionTimerEngine` (deadline state machine with injectable `timeProvider`), `TimerRules`, typed `BreakKind`/`BreakPlan`/`BreakIdeaId`, `StatusPresentation`/`TimeFormatter`, policies (`LongBreakPolicy`, `PreferenceReconciler`, `BreakPlanFactory`, `BreakActionPolicy`), `BreakIdeaDeck`, `SessionSnapshot`, strict-safe preferences (`STRICT_SAFE_PREFERENCES`), `SessionWriteLane`, narrow ports |
| **Composition** | `app/AppContainer.kt`, `AppNavigation.kt`, `VisionApplication.kt` | Manual DI: repositories, shared `TimerStateStoreImpl`, clock, `TimerCommands`, platform adapters, `AppNavigation` targets, and service `TimerSessionController`/delivery graph |
| **Data** | `data/preferences/DataStorePreferencesRepository.kt`, `data/session/DataStoreSessionStore.kt`, `SessionSnapshotCodec.kt`, `BootCount.kt` | DataStore adapters, clamping, v3 codec/validation, boot identity |
| **Service** | `service/VisionTimerService.kt` (manifest adapter), `AndroidTimerServiceHost.kt`, `TimerSessionController.kt`, `SessionRestorer.kt`, `SnapshotWriter.kt`, `TickerController.kt`, `BreakDeliveryCoordinator.kt`, `ServiceTimerCommands.kt`, `ScreenStateReceiver.kt`, `BootReceiver.kt` | Foreground lifecycle/intent mapping, session controller concurrency/restore/ticker/persistence/delivery; controller/delivery depend on narrow ports and injected scope |
| **Platform** | `platform/notification/` (`NotificationHelper`, `NotificationContentFactory`, `NotificationActionFactory`, `NotificationTargets`), `platform/overlay/` (`OverlayManager`, `OverlayStatusAdapter`, `OverlayWindowHost`, `OverlayViewFactory`), `platform/sound/` (`ToneSoundPlayer`, `AndroidVibrationPlayer`, `VibrationSpecs`), `platform/device/AndroidKeyguardState.kt` | Android effect adapters with no UI/service/data imports; notification IDs/channels live in `domain/port/NotificationChannels.kt` |
| **StateStore** | `domain/timer/TimerStateStore.kt` (+ `TimerStateStoreImpl.kt`), app-scoped in `AppContainer` | `StateFlow<TimerStatus>` bridge observers↔service (single writer: `TimerSessionController`) |
| **UI** | `ui/main/`, `ui/breakui/`, `ui/settings/`, `ui/components/`, `ui/text/`, `ui/overlay/` | Compose screens + section composables, `MainViewModel`/`BreakViewModel`, immutable `MainUiState`, permission gating, shared `TimerPresentation`, `BreakOverlayView` content factory; `TimeFormatter`/`StatusPresentation` live in `domain/timer` |
| **Tile/Widget** | `tile/VisionTileService.kt` (+ `TileStatusMapper.kt`), `widget/VisionGlanceWidget.kt` (+ `GlanceWidgetUpdater.kt`) | Quick Settings tile + Glance widget consuming shared `StatusPresentation`/`BreakActionPolicy`; widget owns widget-specific strings/theme |
| **Notifications** | `platform/notification/NotificationHelper.kt`, `NotificationContentFactory.kt`, `NotificationActionFactory.kt`, `NotificationTargets.kt` | Timer ticker (low) + break alert (high, full-screen); channel/ID constants owned by `domain/port/NotificationChannels`; destinations injected via `NotificationTargets` |

Dependency direction is enforced by `ArchitectureDependencyTest`: `domain` imports only Kotlin/coroutines/JDK and `domain.*`; `data` only data/domain/Android libraries; `platform` only platform/domain/Android libraries; `service` only service/domain/platform/app/Android libraries; `ui` only ui/domain/app/Android/Compose libraries (never service/platform/data/overlay internals or static service access); `tile`/`widget` only their own package + domain/app/Android and widget UI text/theme, never service/data/platform internals.

### 1.2 Key Invariants

- **Deadline-based timing**: Every running state stores an absolute `elapsedRealtime()` deadline. Missed ticks (Doze, jank, process death) cannot stretch a session.
- **Monotonic clock only**: `SystemClock.elapsedRealtime()` everywhere. Wall-clock changes (NTP, manual, TZ) never move a deadline.
- **Per-boot session persistence**: `DataStoreSessionStore` (the `SessionRepository` adapter) saves snapshots keyed by `BootCount`. On load it discards snapshots on boot-count mismatch (a current boot count of `-1` never restores anything), on a future `screenOffAtMs`, or on implausible future anchors (exact bounds, no grace: running (`pauseReason == NONE`) Working/Snoozed deadline more than one `totalSeconds` ahead of now; `RestBreak` start in the future) (`data/session/DataStoreSessionStore.kt`).
- **Single source of truth for sound/vibration**: `ToneSoundPlayer` and `AndroidVibrationPlayer` implement the `SoundPlayer`/`VibrationPlayer` ports (`ToneGenerator(STREAM_ALARM)` + `Vibrator`, gated by the prefs passed by the controller/delivery); notification channels stay silent (break channel: `setSound(null, null)` + `enableVibration(false)`), and the break notification builder only calls `setSilent(!soundEnabled)`.
- **Strict mode enforcement**: `BreakActionPolicy` is the single owner across surfaces. In strict mode, break skip requires a 2 s hold on the break screen (overlay or `BreakActivity`); in non-strict mode skip is a plain tap. Notification actions never skip in strict mode, and tile/widget taps open the break screen instead.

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
        val kind: BreakKind = BreakKind.SHORT,
        val ideaId: BreakIdeaId? = null
    ) : TimerStatus
    data class Snoozed(
        val remainingSeconds: Int,
        val totalSeconds: Int,
        val deadlineTimestampMs: Long = 0L,
        val kind: BreakKind = BreakKind.SHORT
    ) : TimerStatus
}

enum class PauseReason { NONE, MANUAL, SCREEN_OFF }

enum class BreakKind { SHORT, LONG } // wire format stays S/L in snapshot v3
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
    val vibrationIntensity: VibrationIntensity = VibrationIntensity.MEDIUM,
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

- **Constructor**: `TimerRules` (or `UserPreferences`, mapped via `toTimerRules()`), `timeProvider: () → Long`, injectable `BreakIdeaDeck` (tests/rotation).
- **Public API**: `start()`, `pause()`, `resume()`, `reset()`, `stop()`, `triggerBreak()`, `completeBreak()`, `snooze()`, `onScreenOff()`, `onScreenOn()`, `updateRules(TimerRules)`, `updatePreferences(UserPreferences)`, `restore(snapshot)`, `tickSecond()`.
- **Extracted policies**: `LongBreakPolicy` owns long-break due/counter/reset/downgrade rules; `PreferenceReconciler` owns active-break resizing vs snoozed downgrade; `BreakPlanFactory` turns kind + rules + idea ID into `BreakPlan`; `BreakIdeaDeck` owns shuffle-bag selection and last-ID restoration.
- **Tick contract**: Called once per second by `TickerController` (owned by `TimerSessionController`). Translates deadline → display values. No state change if values unchanged.
- **Natural break**: If screen off ≥ `naturalBreakMinutes` (default 5), the work accumulator resets and a fresh `Working` cycle starts. Manual pause (`PauseReason.MANUAL`) is **never** auto-cleared.
- **Long-break scheduling**: disabled by default; when enabled, every `longBreakIntervalCycles` cycle is long (`longBreakDurationMinutes * 60`). Counter resets on long break completion, start/reset/stop, and natural breaks; snooze preserves pending type; disabling converts snoozed long to short while an active long break finishes as long.
- **Break suggestions**: every break picks a stable `ideaId` from short/long catalogs via a shuffle bag (no immediate repeat), even when suggestions are hidden; UI resolves copy from string resources or uses fallback copy.
- **Preference changes mid-session**: `updatePreferences()` re-anchors the current state. Work duration reduction can trigger immediate break. Only the matching active break duration (short vs long) can resize or complete the break; display/action preference changes update the visible overlay/notification.

### 3.2 Foreground Service (`VisionTimerService` + `TimerSessionController`)

- **Adapter boundary**: `VisionTimerService` handles only Android lifecycle (`onCreate`, `onStartCommand`, `onConfigurationChanged`, `onDestroy`), intent-action mapping, foreground-service start/stop calls and receiver registration. All session logic lives in `TimerSessionController`.
- **Lifecycle**: Started via `ContextCompat.startForegroundService()` from `ServiceTimerCommands` (tile, widget, notification actions, `BootReceiver`, UI). Start denial returns `false`.
- **Actions** (intent `action`): `START`, `RESTORE`, `PAUSE`, `RESUME`, `RESET`, `STOP`, `SNOOZE`, `TRIGGER_BREAK`, `COMPLETE_BREAK`, `TOGGLE` (strict completion checks `BreakActionPolicy`).
- **Controller collaborators**: `TickerController` (1 s ticks; stopped on screen-off), `SessionRestorer` (bounded restore with pending-command/epoch coordination), `SnapshotWriter` (single-lane saves), `BreakDeliveryCoordinator` (overlay/alert/notification/widget/sound delivery state). Timer notification rebuilds only when its key changes (~1 s while running); widget `updateAll` is throttled to 5 s.
- **Screen receiver**: `ScreenStateReceiver` → controller → `engine.onScreenOff/On()`; screen-off also dismisses overlay and stops ticker.
- **Overlay**: `OverlayManager.showBreakOverlay()` on break start (if `enforcementMode == BLOCKER_OVERLAY`, overlay permission granted, **and the keyguard is not locked** — while locked, the full-screen break notification delivers the break instead).
- **Notifications**: `NotificationHelper` composes channel/ID constants from `NotificationChannels`, copy from `NotificationContentFactory`, actions from `NotificationActionFactory` (which consults `BreakActionPolicy`).
- **Restoration**: `SessionRestorer` loads `SessionSnapshot` via `SessionRepository`, validates boot count + clock-restart/future-anchor checks, applies preferences, saves normalized snapshot and feeds `engine.restore()`. If no valid snapshot and no pending command, the controller stops the service — it never starts a fresh `Working` session on restore failure (fresh start only via `ACTION_START`).

### 3.3 Overlay Manager (`OverlayManager`)

- **Window type**: Always `TYPE_APPLICATION_OVERLAY`, flags `FLAG_LAYOUT_IN_SCREEN | FLAG_KEEP_SCREEN_ON` (no fallback type).
- **Content**: ComposeView rendering `BreakScreenContent` (split into `BreakScreenSections.kt`: header/guidance/countdown/actions/skip confirmation) with its own `LifecycleOwner` + `SavedStateRegistryOwner`.
- **Strict mode**: `BreakActionPolicy.requiresHoldToSkip()` selects hold-to-confirm (≥ 2 s, `HOLD_TO_SKIP_MS = 2000L`); in non-strict mode skip is a plain tap. Snooze always available.
- **Configuration changes**: `onConfigurationChanged()` calls `updateViewLayout()`.

### 3.4 Break Activity (`BreakActivity` + `BreakViewModel`)

- **Launch**: Full-screen intent from break notification (`AppNavigation.breakPendingIntent()` via `NotificationTargets`).
- **Lock screen**: `showWhenLocked=true`, `turnScreenOn=true`, `FLAG_KEEP_SCREEN_ON`.
- **Back handling**: Always swallowed; skip requires the visible control (strict: 2 s hold; non-strict: plain tap).
- **State holder**: `BreakViewModel` owns fail-closed preference loading (`strictSafeOnError`), cold-start guard (2 s timeout; finishes if no `RestBreak` observed and after a break leaves), skip gate (`BreakActionPolicy.canSkipFromBreakScreen`), and skip/snooze dispatch through `TimerCommands`.
- **Activity**: thin Compose host; renders `BreakScreenContent` with resolved suggestion strings and collects `status`/`preferences`/`shouldFinish`.

### 3.5 Quick Settings Tile (`VisionTileService`)

- **States**: `TileStatusMapper` maps `TimerStatus` → tile state + subtitle text using shared `StatusPresentation` classification/formatting from `domain/timer` (tile-specific string resources only).
- **Tap**: `BreakActionPolicy.tapAction()` opens the break screen in strict mode during a break; otherwise `TimerCommands.toggle()` → service resolves after restore.
- **Long press**: No long-press handling in code (platform default applies).

### 3.6 Glance Widget (`VisionGlanceWidget`)

- **Sizes**: Small (110×70 dp), Large (180×110 dp).
- **Content**: Title (large only), status text (`TimerPresentation.title()`), action button (`TimerPresentation.actionLabel()`); widget and tile share `StatusPresentation`/`TimeFormatter` classification and formatting while each keeps its own string resources. `domain/port/NotificationChannels` is the single owner for channel/notification IDs.
- **Button action**: `BreakActionPolicy.tapAction()` — strict mode + break opens `BreakActivity`; otherwise `WidgetToggleActionCallback` → `TimerCommands.toggle()`.
- **Strict mode read**: Initial prefs are read with a 500 ms timeout (`withTimeoutOrNull(500L) { prefsFlow.first() }`), falling back to `UserPreferences(strictMode = true)` on timeout/failure; the composition flow additionally uses the shared `strictSafeOnError` fallback on any read failure, so first composition never assumes non-strict.

---

## 4. Persistence & Boot Handling

### 4.1 DataStores

| Store | Name | Keys | Scope |
|-------|------|------|-------|
| Preferences | `vision_preferences` | All `UserPreferences` fields | User |
| Session | `vision_session` | `active_session_snapshot` (encoded `SessionSnapshot`) | Per-boot |

### 4.2 Boot Count (`data/session/BootCount.kt`)

- `BootCount.kt` (`currentBootCount()`) reads `Settings.Global.BOOT_COUNT`, returning `-1` on failure/unavailable; no counter is stored in `SharedPreferences`. On `BOOT_COMPLETED`, `BootReceiver` clears the saved session on the shared write lane before reading preferences.
- `DataStoreSessionStore.load(bootCount, elapsedRealtime())` compares snapshot `bootCount` with current. Mismatch → discard; a current boot count of `-1` (unavailable) discards always — nothing is restored without boot identity.
- Load also discards on a future `screenOffAtMs` and on implausible future anchors (exact bounds, no grace: a running (`pauseReason == NONE`) Working or Snoozed deadline more than `totalSeconds` ahead of `now`, or a `RestBreak` start in the future; a paused Working deadline is stale/ignored and unchecked).

### 4.3 Start-on-Boot

- On both `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`, `BootReceiver` clears the saved snapshot on the write lane first, then reads prefs; only if `preferences.startOnBoot == true` does it call `VisionTimerService.start(context)` (`ACTION_START`, fresh session — the previous session is never restored via boot/update).
- Service `RESTORE` action is a no-op on a live service; restore runs in `onCreate`. If no valid snapshot, the service `stopSelf()`s (never a fresh `Working` start).

---

## 5. Testing Strategy

### 5.1 Unit Tests (`test/`)

- **Engine/policies**: `VisionTimerEngineTest.kt`, characterization tests, `LongBreakPolicyTest.kt`, `BreakActionPolicyTest.kt`, `StrictSafePreferencesTest.kt` — fake clock, pure policy matrices.
- **Session store**: `data/SessionStoreTest.kt` — boot count mismatch, clock restart, far-future deadlines; `SessionSnapshotCodecTest.kt` + characterization codec corpus — v3 bounds/round-trips.
- **Preferences**: `data/PreferencesRepositoryTest.kt` — clamping, defaults, enum fallback.
- **State holders**: `ui/MainViewModelTest.kt`, `ui/breakui/BreakViewModelTest.kt` — UI state, fail-closed reads, cold-start guard, skip gating, command dispatch.
- **Presentation/surfaces**: `ui/text/TimerPresentationTest.kt`, `ui/BreakScreenContentTest.kt`, `ui/MainScreenTest.kt`, `ui/SettingsScreenTest.kt`, tile/widget tests.
- **Overlay**: `overlay/OverlayManagerTest.kt` — Robolectric, verifies `canDrawOverlays` gating.
- **Controller (pure JVM)**: `service/TimerSessionControllerTest.kt` — fake ports + `StandardTestDispatcher` for foreground denial, restore timeout, epoch supersession, pending toggles and bounded stop-clear.
- **Architecture**: `ArchitectureDependencyTest.kt` — full layer import matrix + no UI→service/overlay/static access (zero new dependencies).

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
| `release.yml` | workflow_dispatch on main (`bump`) / tag `v*` | Prepare verifies build, signed APK and CycloneDX BOM on a `release/vX` branch, pushes it and opens the PR using the `RELEASE_TOKEN` repository secret (fine-grained PAT: Contents write for branch push/delete, Pull requests write for PR create/merge, Actions read for polling required workflow jobs (fine-grained PATs lack a Checks permission); required so the PR triggers `pull_request` required checks under the ruleset) → merges after checks pass → tags merged main commit → tag-only build posts signed APK, SHA-256, SBOM, cosign bundle, attestation and GitHub Release, then dispatches Store Metadata Validation; no direct main push |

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
| New break idea | `domain/ideas/BreakIdeaCatalog.kt` + `BreakIdeaId` + strings + `ui/breakui/BreakIdeaText.kt` | Exhaustive UI mapping catches missing copy at compile/test time |
| New break kind | `domain/timer/BreakPlan.kt` (`BreakKind`), policies, codec wire mapping | Surfaces branch through `StatusPresentation`/`TimerPresentation`/`BreakActionPolicy`; snapshot v3 wire stays `S`/`L` |
| New surface | Narrow port in `domain/port/` + presenter using `StatusPresentation`/`TimerPresentation`/`BreakActionPolicy` | Wire into `AppContainer`/`AppNavigation`; engine unchanged |
| Snapshot v4 | `data/session/SessionSnapshotCodec.kt` + validators | Domain `TimerStatus` model untouched |
| New setting | `UserPreferences` + `PreferenceLimits` + `PreferencesRepository` + `SettingsActions`/`SettingsSections` | Add to `TimerRules` only if engine consumes it |
| New enforcement mode | `EnforcementMode` enum + `BreakActionPolicy` + delivery adapters | Add `FULLSCREEN_ACTIVITY` etc. |
| New platform adapter | Implement domain port + wire in `AppContainer` | UI/domain unchanged |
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
│       ├── VisionApplication.kt            # App entry; owns applicationScope + AppContainer
│       ├── app/
│       │   ├── AppContainer.kt              # Manual DI: repositories, store, clock, commands, platform adapters, controller graph
│       │   └── AppNavigation.kt             # NotificationTargets + break/main Intent wiring
│       ├── crash/CrashLogWriter.kt         # Internal crash log (no network)
│       ├── data/
│       │   ├── preferences/DataStorePreferencesRepository.kt # DataStore impl + key mapping/clamping
│       │   └── session/
│       │       ├── DataStoreSessionStore.kt # SessionRepository impl, clock-restart checks
│       │       ├── SessionSnapshotCodec.kt  # Snapshot v3 codec + validation
│       │       └── BootCount.kt             # Boot counter
│       ├── domain/
│       │   ├── timer/                       # TimerState, BreakPlan, StatusPresentation, TimeFormatter, TimerStateStore, VisionTimerEngine
│       │   ├── policy/                      # LongBreakPolicy, PreferenceReconciler, BreakPlanFactory, BreakActionPolicy
│       │   ├── ideas/                       # BreakIdeaId, BreakIdeaCatalog, BreakIdeaDeck
│       │   ├── snapshot/SessionSnapshot.kt  # Snapshot model + isResumable
│       │   ├── settings/                    # UserPreferences, TimerRules, PreferencesRepository port, strict-safe helpers
│       │   ├── session/SessionWriteLane.kt  # Single sequential session write dispatcher
│       │   ├── util/CancellableRunCatching.kt # Cancellation-safe runCatching
│       │   └── port/                        # SessionRepository, TimerCommands, TimerServiceActions, TimerServiceHost, ScreenStateSource, SoundPlayer, VibrationPlayer, WidgetUpdater, BreakOverlay, TimerNotifications, KeyguardState, NotificationChannels
│       ├── platform/
│       │   ├── notification/                # NotificationHelper, ContentFactory, ActionFactory, NotificationTargets
│       │   ├── overlay/                     # OverlayManager (BreakOverlay), OverlayStatusAdapter, OverlayWindowHost, OverlayViewFactory
│       │   ├── sound/                       # ToneSoundPlayer, AndroidVibrationPlayer, VibrationSpecs
│       │   └── device/AndroidKeyguardState.kt
│       ├── service/
│       │   ├── VisionTimerService.kt        # Thin foreground-service adapter (manifest class)
│       │   ├── AndroidTimerServiceHost.kt   # TimerServiceHost Android implementation
│       │   ├── TimerSessionController.kt    # Session/command/lifecycle owner (pure Kotlin, port-injected)
│       │   ├── SessionRestorer.kt, SnapshotWriter.kt, TickerController.kt, BreakDeliveryCoordinator.kt
│       │   ├── ServiceTimerCommands.kt      # TimerCommands intent implementation
│       │   ├── ScreenStateReceiver.kt       # ScreenStateSource Android implementation
│       │   ├── BootReceiver.kt
│       ├── tile/                            # VisionTileService, TileStatusMapper
│       ├── widget/                          # VisionGlanceWidget, VisionWidgetReceiver, GlanceWidgetUpdater
│       ├── ui/
│       │   ├── main/                        # MainActivity, MainViewModel, MainUiState, MainScreen + sections
│       │   ├── breakui/                     # BreakActivity, BreakViewModel, BreakScreenContent/Sections, BreakIdeaText
│       │   ├── overlay/BreakOverlayView.kt  # Compose overlay content view factory
│       │   ├── settings/                    # SettingsScreen, SettingsSections, SettingsActions
│       │   ├── components/                  # SettingsCard, OptionChip, ToggleRow, PermissionGateCard
│       │   ├── text/TimerPresentation.kt    # Widget status/action labels
│       │   ├── theme/                       # Color, Theme, VisionGlanceColorProviders
├── .github/workflows/
│   ├── ci.yml, instrumented.yml, codeql.yml, scorecard.yml, release.yml
├── scripts/update_fdroid_metadata.py       # F-Droid recipe updater
├── metadata/in.rahulja.vision202020.yml    # F-Droid recipe (pinned to commit)
├── version.properties                      # versionCode/versionName (committed)
├── settings.gradle.kts                     # GCS Maven mirror config
└── gradle/libs.versions.toml               # Dependency versions
```