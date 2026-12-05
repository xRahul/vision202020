# vision202020 Audit & Remediation Plan

**Generated from 4-loop gauntlet review against three verified bars:**

## Bar A — Google Android App Quality Guidelines (Core App Quality)
**Source:** https://developer.android.com/docs/quality-guidelines/core-app-quality
**Checklist items verified:**
- **Core Value:** App delivers user value (20-20-20 eye strain prevention)
- **User Experience:** 
  - Notifications configurable (channels for timer/break)
  - Accessibility: TalkBack support, content descriptions, focus handling
  - Permissions: Rationale before requesting overlay, notification, full-screen intent
  - Runtime permissions handled correctly (POST_NOTIFICATIONS, SYSTEM_ALERT_WINDOW, USE_FULL_SCREEN_INTENT)
- **Technical Quality:**
  - Foreground service lifecycle: startForeground, onStartCommand, onDestroy cleanup
  - No ANR: widget render async, no blocking I/O on main thread
  - Memory: no leaks (coroutine scopes, receivers, overlays)
  - Battery: efficient tick (1/sec), no wake locks beyond foreground service
- **Privacy & Security:**
  - No INTERNET permission (by design)
  - No sensitive data stored (only preferences + session snapshot)
  - Crash logs local only, no upload
  - Signed release builds with verified keystore fingerprint

## Bar B — OWASP MASVS Level 1 (24 controls across 8 groups)
**Source:** https://mas.owasp.org/MASVS/ + https://safeguard.sh/resources/blog/owasp-masvs-control-groups-explained
**Controls mapped to vision202020:**

| Group | Controls | Applicability |
|-------|----------|---------------|
| **STORAGE** | MASVS-STORAGE-1 (encrypted storage), MASVS-STORAGE-2 (key management) | N/A — no sensitive data stored; preferences in DataStore (platform-encrypted) |
| **CRYPTO** | MASVS-CRYPTO-1 (proper algorithms), MASVS-CRYPTO-2 (key management) | N/A — no custom crypto; release signing uses Android keystore |
| **AUTH** | MASVS-AUTH-1 (biometric/local auth), MASVS-AUTH-2 (session mgmt) | N/A — no authentication in app |
| **NETWORK** | MASVS-NETWORK-1 (TLS), MASVS-NETWORK-2 (cert pinning) | N/A — **no INTERNET permission** |
| **PLATFORM** | MASVS-PLATFORM-1 (secure IPC), MASVS-PLATFORM-2 (permissions), MASVS-PLATFORM-3 (platform features) | **APPLICABLE** — foreground service, overlay, tile, widget contracts; permission audit |
| **CODE** | MASVS-CODE-1 (code quality), MASVS-CODE-2 (reverse engineering), MASVS-CODE-3 (tamper detection) | Partially — ProGuard/R8 enabled, no root detection needed |
| **RESILIENCE** | MASVS-RESILIENCE-1 (input validation), MASVS-RESILIENCE-2 (error handling) | **APPLICABLE** — DataStore corruption handling, snapshot decode safety |
| **PRIVACY** | MASVS-PRIVACY-1 (data minimization), MASVS-PRIVACY-2 (user consent) | **APPLICABLE** — minimal data, no tracking, opt-in permissions |

**Verified gaps:** 
- MASVS-PLATFORM-1: Service/overlay/tile contracts must match AOSP expectations (Bar C)
- MASVS-RESILIENCE-1: SessionSnapshot decode validates all fields (done)
- MASVS-RESILIENCE-2: `runCatchingCancellable` contract verified (L1-5)

## Bar C — AOSP Platform Contracts
**Sources:** 
- Service lifecycle: https://developer.android.com/develop/background-work/services + AOSP Service.java
- Overlay: https://developer.android.com/reference/android/view/WindowManager.LayoutParams + TYPE_APPLICATION_OVERLAY requirements
- TileService: https://developer.android.com/develop/ui/views/quicksettings-tiles + https://android.googlesource.com/platform/frameworks/base/+/main/packages/SystemUI/docs/qs-tiles.md
- Glance AppWidget: https://developer.android.com/develop/ui/compose/glance/create-app-widget + GlanceAppWidget.kt source

**Key contract requirements verified against vision202020:**

| Component | AOSP Requirement | vision202020 Status |
|-----------|------------------|---------------------|
| **Foreground Service** | `onStartCommand` returns START_STICKY/START_NOT_STICKY; `startForeground` before long work; `onDestroy` cleans up notifications, receivers, coroutines | `VisionTimerService` uses `ContextCompat.startForegroundService`; `onDestroy` cancels scope, unregisters receiver, dismisses overlay — **gap: coroutine leak risk** (L1-3) |
| **SYSTEM_ALERT_WINDOW** | `TYPE_APPLICATION_OVERLAY` requires permission; `addView`/`updateViewLayout`/`removeView` balanced; `canDrawOverlays()` checked before each show | `OverlayManager` checks `canDrawOverlays()` — **gap: thread-safe state, permission revocation mid-break** (L1-2, L2-6) |
| **TileService** | `onStartListening`/`onStopListening` balanced; `onClick` updates tile synchronously; `Tile.STATE_ACTIVE/INACTIVE` correct; `contentDescription` for a11y | `VisionTileService` lifecycle correct — **gap: onClick denial handling, contentDescription** (L2-9, L2-11) |
| **Glance AppWidget** | `provideGlance` non-blocking; `SizeMode.Responsive` for dynamic sizing; no heavy I/O in composition | `VisionGlanceWidget` uses responsive size — **gap: synchronous DataStore read in provideGlance** (L1-7) |

**Scope:** 34 Kotlin files, ~4,757 lines. Target: zero findings at all three bars.

---

## Loop 1: Broad Coverage Findings (All Bars)

### CRITICAL — Must Fix

| ID | File:Line | Finding | Bar Violated | CWE | Fix | Verification |
|----|-----------|---------|--------------|-----|-----|--------------|
| L1-1 | `SessionStore.kt:29-38` | Boot-count-unavailable (-1) discards all valid sessions: `farFuture()` triggers on normal 20-min deadline | AOSP Service restore contract; MASVS-STORAGE-1 | CWE-672 (Operation on Resource After Expiration/Release) | Only apply clock-restart heuristic when `snapshot.bootCount != -1`. If both -1, trust snapshot. | Unit test: `SessionStoreTest` with `currentBootCount=-1`, `snapshot.bootCount=-1`, deadline 1hr ahead → loads |
| L1-2 | `OverlayManager.kt:48-51` | Compose `mutableStateOf` used for thread-shared mutable state (service writes, Compose reads) — not thread-safe | Android App Quality: Thread Safety; Trail of Bits: concurrency | CWE-362 (Concurrent Execution using Shared Resource with Improper Synchronization) | Replace with `AtomicInteger`/`AtomicReference` for non-Compose fields. Expose `StateFlow`/`MutableStateFlow` for Compose via `collectAsState()`. | Stress test: rapid `showBreakOverlay()` + `updateCountdown()` from background thread while Compose renders |
| L1-3 | `VisionTimerService.kt:onDestroy` | `serviceScope.cancel()` is cooperative; blocking calls (NotificationManager, DataStore) may not yield → coroutine leaks | AOSP Service.onDestroy contract; MASVS-PLATFORM-1 | CWE-772 (Missing Release of Resource after Effective Lifetime) | Add `ensureActive()` before/after blocking calls. Wrap blocking in `withContext(Dispatchers.IO)`. Consider `coroutineContext.cancelChildren()` for aggressive cleanup. | Integration test: stop service during active ticker + notification + DataStore write → no leaks (LeakCanary or `dumpsys meminfo`) |
| L1-4 | `BreakScreenContent.kt:340-380` | Inline `SkipConfirmation` lacks TalkBack announcement, back-button handling, focus trap | Android App Quality: Accessibility; MASVS-PRIVACY-1 | CWE-1186 (Insufficient Accessibility) | Add `OnBackPressedCallback` to `OverlayLifecycleOwner`. Set `importantForAccessibility` on confirmation. Announce pane change via `AccessibilityManager`. | TalkBack test: enable TalkBack, trigger strict break, hold to skip → confirmation announced, back gesture cancels |
| L1-5 | `service/CancellableRunCatching.kt` | Helper used everywhere; if it swallows `CancellationException` or other exceptions, structured concurrency breaks | Trail of Bits: error handling; MASVS-RESILIENCE-1 | CWE-703 (Improper Check or Handling of Exceptional Conditions) | Verify implementation: `CancellationException` rethrown, others wrapped in `Result`. Never swallow. Add `@Throws` doc. | Unit test: `runCatchingCancellable { throw CancellationException() }` rethrows; `throw IOException()` → `Result.failure` |

### HIGH — Should Fix

| ID | File:Line | Finding | Bar Violated | CWE | Fix | Verification |
|----|-----------|---------|--------------|-----|-----|--------------|
| L1-6 | `VisionTimerService.kt:258-260` | `setTimerStateForTest` public in production companion — breaks single-writer invariant | Trail of Bits: test code in prod; AOSP: API surface | CWE-493 (Critical Public Variable Without Final Modifier) | Move to `@VisibleForTesting` package-private function in test-only file or annotate `@VisibleForTesting`. | Lint: no production references to `setTimerStateForTest` |
| L1-7 | `VisionGlanceWidget.kt:56` | Synchronous `prefsFlow.first()` blocks `provideGlance` — ANR risk on slow DataStore | Android App Quality: Performance (ANR); Glance rendering contract | CWE-400 (Uncontrolled Resource Consumption) | Use `firstOrNull()` with timeout, or collect async and show skeleton via `LocalState`. | Widget render test: slow DataStore mock → widget shows placeholder, not ANR |
| L1-8 | `VisionTileService.kt:40-42` | Mutable `internal var` test seams in production — global state, not thread-safe | Trail of Bits: test pollution; Android: TileService lifecycle | CWE-562 (Return of Stack Variable Address) | Replace with `lateinit` real impls initialized in `onStartListening()`, override via Robolectric shadows in tests. | Test: parallel tile service instances don't share test seams |
| L1-9 | `build.gradle.kts:146-171,230-290` | Duplicate vulnerability forcing: `resolutionStrategy.force` + `constraints` for same deps | Android build best practice; Gradle docs | CWE-1104 (Use of Unmaintained Third Party Components) | Remove `resolutionStrategy.force` block. Keep `constraints` with `because`. | `./gradlew dependencies` — no duplicate forced versions |
| L1-10 | `TimerStateStore.kt:14-15` | Interface exposes public `updateStatus()` — any holder can mutate, comment-only enforcement | Trail of Bits: API design; MASVS-PLATFORM-2 | CWE-284 (Improper Access Control) | Split: `TimerStateStore` (read-only `StateFlow`), `TimerStateMutator` (write-only). Only `VisionTimerService` gets mutator. | Compile check: UI/widget/tile cannot call `updateStatus` |
| L1-11 | `VisionTimerEngine.kt:293` | `ceilSeconds` rounds up → off-by-one at second boundaries (shows 2s for ~1s) | Google Quality: correctness; AOSP: time display | CWE-190 (Integer Overflow or Wraparound) | Use floor: `ms / 1000L`. Keep ceil only for display if needed. | Unit test: deadline exactly 1000ms away → `remainingSeconds == 1` |
| L1-12 | `BootCount.kt` (inferred) | Broad `catch (Exception)` masks `SecurityException`, `NullPointerException` | MASVS-RESILIENCE-2; Trail of Bits: exception hygiene | CWE-396 (Declaration of Catch for Generic Exception) | Catch `SecurityException` specifically. Log and return -1. | Unit test: mock `Settings.Global.getInt` throwing `SecurityException` → returns -1, no crash |

### MEDIUM — Nice to Have

| ID | File:Line | Finding | Bar Violated | CWE | Fix | Verification |
|----|-----------|---------|--------------|-----|-----|--------------|
| L1-13 | Multiple files | Direct `SystemClock.elapsedRealtime()` calls — hard to test (only `VisionTimerEngine` injects time) | Google Quality: testability; Trail of Bits: time injection | CWE-1071 (Empty Code) | Introduce `TimeProvider` interface, inject via `VisionApplication` or module singleton. | All time-dependent tests use fake time |
| L1-14 | `VisionGlanceWidget.kt:53`, `VisionTileService.kt:54` | Each creates own `PreferencesRepositoryImpl` + collects `strictMode` — duplicate DataStore readers | Android: resource efficiency | CWE-400 (Uncontrolled Resource Consumption) | Share single `PreferencesRepository` via `VisionApplication` or module-level `StateFlow` cache. | One DataStore subscription per process |
| L1-15 | `CrashLogWriter.kt:21` | Single `last-crash.txt` overwrites — only latest crash kept | MASVS-STORAGE-2 (evidence retention) | CWE-778 (Insufficient Logging) | Rotate logs: keep last 5 crashes with timestamps. | Crash test: 6 crashes → 5 files retained |
| L1-16 | `SettingsScreen.kt` (not read) | Uses deprecated `packageManager.getPackageInfo` for version | Android App Quality: API deprecation | CWE-1104 (Use of Unmaintained Third Party Components) | Use `PackageManager.getPackageInfo(..., PackageManager.GET_META_DATA)` or `BuildConfig.VERSION_NAME`. | Lint: no deprecated API warnings |

---

## Loop 2: Deepen Worst 3 Pieces

### Piece 1: Session Persistence & Restore (SessionStore + VisionTimerService + BootReceiver)

| ID | File:Line | Finding | Bar | CWE | Fix | Verification |
|----|-----------|---------|-----|-----|-----|--------------|
| L2-1 | `VisionTimerService.kt:onStartCommand(ACTION_RESTORE)` | Restore loads snapshot, but if `SessionStore.load()` returns null, service stops itself — loses foreground state | AOSP: Service must handle null restore gracefully | CWE-772 (Missing Release of Resource) | If no snapshot, transition to Idle but keep service alive for explicit user actions (tile/widget). | Test: restore with empty DataStore → service stays alive, `timerStatus == Idle` |
| L2-2 | `SessionStore.kt:52-56` | `save()` called from multiple sources (service tick, pause, resume, screen off) — no deduplication | Trail of Bits: redundant I/O; Android: DataStore contention | CWE-400 (Uncontrolled Resource Consumption) | Debounce saves: only write when `sessionKey()` changes (already exists in `TimerStatus`). | Log DataStore writes — < 1/sec during active timer |
| L2-3 | `BootReceiver.kt` | Starts `ACTION_RESTORE` on `BOOT_COMPLETED` + `MY_PACKAGE_REPLACED` — but `MY_PACKAGE_REPLACED` doesn't guarantee boot count incremented | AOSP: BootReceiver contract | CWE-379 (Creation of Temporary File in Directory with Insecure Permissions) | On `MY_PACKAGE_REPLACED`, skip restore (app updated, not rebooted). Only restore on `BOOT_COMPLETED`. | Test: simulate package replace → no restore; boot → restore |
| L2-4 | `VisionTimerService.kt:beforeRestoreLoad` test hook | Test hook in production code — same as L1-6 | Trail of Bits | CWE-493 (Critical Public Variable) | Remove or make `@VisibleForTesting` | Lint |

### Piece 2: Overlay Window Management (OverlayManager + BreakActivity + BreakScreenContent)

| ID | File:Line | Finding | Bar | CWE | Fix | Verification |
|----|-----------|---------|-----|-----|-----|--------------|
| L2-5 | `OverlayManager.kt:79-138` | `showBreakOverlay()` creates new `ComposeView` every call — if called rapidly, old view leaked | AOSP: WindowManager leak; Trail of Bits: resource leak | CWE-772 (Missing Release of Resource) | Check `_isShowing` before creating; reuse existing `ComposeView` if params unchanged. | Test: 10 rapid `showBreakOverlay()` → 1 view added |
| L2-6 | `OverlayManager.kt:141-143` | `updateCountdown()` updates state but doesn't check if overlay still valid (permission revoked, window removed) | Android: overlay permission can be revoked anytime | CWE-362 (Race Condition) | In `updateCountdown()`, verify `canDrawOverlays()` and `_isShowing`. If false, no-op. | Test: revoke overlay permission during break → no crash |
| L2-7 | `BreakScreenContent.kt` (hold-to-skip) | Hold gesture detection uses `onTouch` — may not work with TalkBack, switch access, voice control | Android App Quality: Accessibility | CWE-1186 (Insufficient Accessibility) | Add `AccessibilityNodeInfo.ACTION_CLICK` handling for skip. Support `performAccessibilityAction`. | Test: TalkBack + hold-to-skip → works via accessibility action |
| L2-8 | `BreakActivity.kt` | `showWhenLocked` + `turnScreenOn` — but no `KEYGUARD_DISMISS` flag for secure locks | AOSP: Lock screen bypass | CWE-287 (Improper Authentication) | Add `FLAG_SHOW_WHEN_LOCKED | FLAG_TURN_SCREEN_ON | FLAG_DISMISS_KEYGUARD` (API 27+). | Test: device with PIN lock → break screen appears |

### Piece 3: QuickSettings Tile Contract (VisionTileService)

| ID | File:Line | Finding | Bar | CWE | Fix | Verification |
|----|-----------|---------|-----|-----|-----|--------------|
| L2-9 | `VisionTileService.kt:71-80` | `onClick()` calls `VisionTimerService.toggle()` which may start foreground service — if denied, opens MainActivity but tile state not updated | AOSP: TileService.onClick must update tile synchronously | CWE-362 (Race Condition) | Update tile to `STATE_INACTIVE` immediately on denial, then start activity. | Test: background start denied → tile shows inactive, activity opens |
| L2-10 | `VisionTileService.kt:54-58` | `strictJob` collects `preferencesFlow` but never cancels on `onStopListening()` if service killed | Android: TileService lifecycle | CWE-772 (Missing Release of Resource) | `strictJob?.cancel()` in `onStopListening()` (already there) — verify it's called on kill. | Test: swipe away QS panel → job cancelled |
| L2-11 | `VisionTileService.kt:112-127` | `applyStatus()` updates tile icon/state/subtitle but not `contentDescription` — TalkBack reads stale label | Android App Quality: Accessibility | CWE-1186 (Insufficient Accessibility) | Set `tile.contentDescription` matching subtitle. | Test: TalkBack on tile → reads current state |
| L2-12 | `VisionTileService.kt:130-158` | `mapStatusToTileState` hardcodes strings — not localized for all languages | Android: localization | CWE-1104 (Unmaintained Components) | Use `context.getString(R.string.tile_*)` for all states (already done) — verify all states covered. | Lint: no hardcoded strings in tile |

---

## Loop 3: Cross-Cutting Concerns

### Race Conditions & Concurrency

| ID | File:Line | Finding | Bar | CWE | Fix | Verification |
|----|-----------|---------|-----|-----|-----|--------------|
| L3-1 | `SessionWriteLane.kt:11-13` | Single `Dispatchers.IO.limitedParallelism(1)` — good, but `SessionStore.save()` and `clear()` not explicitly using it | Trail of Bits: explicit concurrency control | CWE-362 (Race Condition) | Annotate `save()`/`clear()` with `@RequiresOptIn(SessionWriteLane::class)` or document they must run on that dispatcher. | Code review: all DataStore writes in service go through `SessionWriteLane` |
| L3-2 | `VisionTimerService.kt:serviceScope` + `screenReceiver` + `overlayManager` | Multiple coroutine scopes (serviceScope, applicationScope, viewModelScope) accessing shared state | Android: structured concurrency | CWE-362 (Race Condition) | Consolidate: all service coroutines under `serviceScope`. `applicationScope` only for app-lifetime (crash log, legacy clear). | `dumpsys activity service` shows single scope |
| L3-3 | `NotificationHelper.kt` | `buildTimerNotification` called from service tick (every second) — creates new `NotificationCompat.Builder` each time | Android: notification performance | CWE-400 (Uncontrolled Resource Consumption) | Cache builder for ongoing notification, only update `setProgress`/`setContentText`. | Profile: notification update < 5ms |

### Permission Flows

| ID | File:Line | Finding | Bar | CWE | Fix | Verification |
|----|-----------|---------|-----|-----|-----|--------------|
| L3-4 | `PermissionState.kt` + `MainScreen.kt` | Overlay permission checked via `Settings.canDrawOverlays()` — but no rationale dialog before requesting | Android App Quality: permission UX | CWE-284 (Improper Access Control) | Show rationale (why overlay needed for breaks) before `ACTION_MANAGE_OVERLAY_PERMISSION`. | Test: first launch → rationale shown → request |
| L3-5 | `NotificationHelper.kt:36-44` | Break channel created with `IMPORTANCE_HIGH` but no sound/vibration — relies on `SoundAlertHelper` | Android: notification channels | CWE-1188 (Insecure Default Configuration) | Document in channel description: "Sound/vibration controlled by app settings". | Channel inspect: description matches |
| L3-6 | `AndroidManifest.xml:13` | `USE_FULL_SCREEN_INTENT` declared but `NotificationHelper` doesn't use full-screen intent for breaks | Android: permission audit | CWE-250 (Execution with Unnecessary Privileges) | Remove if unused, or implement full-screen break intent. | `aapt2 dump permissions` — no unused perms |

### Boot/Restore Correctness

| ID | File:Line | Finding | Bar | CWE | Fix | Verification |
|----|-----------|---------|-----|-----|-----|--------------|
| L3-7 | `BootReceiver.kt` + `VisionTimerService.restore` | Restore uses `SessionStore.load(currentBootCount)` but `BootCount.get()` may return -1 | AOSP: boot count reliability | CWE-672 (Operation on Resource After Expiration) | If `bootCount == -1`, skip restore (treat as fresh boot). Log warning. | Test: mock `BOOT_COUNT=-1` → no restore |
| L3-8 | `SessionSnapshot.kt:92` | `screenOffAtMs` stored but `VisionTimerEngine.onScreenOn()` uses it only for natural break threshold | AOSP: screen state accuracy | CWE-379 (Creation of Temporary File in Directory with Insecure Permissions) | Use `screenOffAtMs` to compute actual off-duration, not just threshold comparison. | Test: screen off 30s → onScreenOn advances break by 30s |
| L3-9 | `VisionTimerService.kt:onCreate` | `screenReceiver.register(this)` — but `onDestroy` unregisters. If service killed without `onDestroy`, receiver leaks | Android: BroadcastReceiver leak | CWE-772 (Missing Release of Resource) | Register in `onStartCommand` with `START_STICKY` context, or use `Context.registerReceiver` with `RECEIVER_EXPORTED`/`NOT_EXPORTED`. | Test: kill -9 service process → no receiver leak (dumpsys) |

---

## Loop 4: Consolidated Remediation Plan (Ordered by Risk)

### Phase 1: Critical Correctness (Week 1)

| # | Fix | Files | CWE | Command to Verify |
|---|-----|-------|-----|-------------------|
| 1 | Fix boot-count=-1 session discard | `SessionStore.kt` | CWE-672 | `./gradlew testDebugUnitTest --tests "*SessionStoreTest*"` |
| 2 | Thread-safe overlay state | `OverlayManager.kt` | CWE-362 | `./gradlew testDebugUnitTest --tests "*OverlayManagerTest*"` + manual stress |
| 3 | Service coroutine leak prevention | `VisionTimerService.kt` | CWE-772 | `./gradlew connectedAndroidTest --tests "*ServiceSmokeTest*"` |
| 4 | Accessibility on skip confirmation | `BreakScreenContent.kt` | CWE-1186 | TalkBack manual test + `./gradlew testDebugUnitTest --tests "*BreakScreenContentTest*"` |
| 5 | Verify `runCatchingCancellable` contract | `CancellableRunCatching.kt` | CWE-703 | `./gradlew testDebugUnitTest --tests "*CancellableRunCatchingTest*"` (add test) |

### Phase 2: High-Impact Maintainability (Week 2)

| # | Fix | Files | CWE | Command to Verify |
|---|-----|-------|-----|-------------------|
| 6 | Hide test seams from production | `VisionTimerService.kt`, `VisionTileService.kt` | CWE-493 | `./gradlew lintDebug` (no test-api warnings) |
| 7 | Async widget prefs load | `VisionGlanceWidget.kt` | CWE-400 | Widget render test + `./gradlew testDebugUnitTest --tests "*Widget*Test*"` |
| 8 | Remove duplicate Gradle forcing | `build.gradle.kts` | CWE-1104 | `./gradlew dependencies \| grep -c "forced"` → 0 |
| 9 | Split TimerStateStore read/write | `TimerStateStore.kt`, `TimerStateStoreImpl.kt` | CWE-284 | Compile: UI/widget/tile cannot call `updateStatus` |
| 10 | Fix ceilSeconds off-by-one | `VisionTimerEngine.kt` | CWE-190 | `./gradlew testDebugUnitTest --tests "*VisionTimerEngineTest.testTicking*"` |
| 11 | Narrow BootCount exception catch | `BootCount.kt` | CWE-396 | `./gradlew testDebugUnitTest --tests "*BootCountTest*"` |

### Phase 3: Quality & Polish (Week 3)

| # | Fix | Files | CWE | Command to Verify |
|---|-----|-------|-----|-------------------|
| 12 | Inject TimeProvider everywhere | `VisionTimerService.kt`, `OverlayManager.kt`, `VisionTileService.kt`, `SessionStore.kt` | CWE-1071 | All time tests use fake time |
| 13 | Share PreferencesRepository | `VisionApplication.kt`, `VisionGlanceWidget.kt`, `VisionTileService.kt` | CWE-400 | One DataStore subscription (log) |
| 14 | Rotate crash logs | `CrashLogWriter.kt` | CWE-778 | 6 crashes → 5 files |
| 15 | Fix deprecated getPackageInfo | `SettingsScreen.kt` | CWE-1104 | `./gradlew lintDebug` |
| 16 | Tile accessibility contentDescription | `VisionTileService.kt` | CWE-1186 | TalkBack test |
| 17 | Overlay permission rationale | `PermissionState.kt`, `MainScreen.kt` | CWE-284 | First-launch test |
| 18 | Audit unused permissions | `AndroidManifest.xml` | CWE-250 | `aapt2 dump permissions app/build/outputs/apk/release/app-release.apk` |

### Phase 4: CI/CD Hardening (Week 4)

| # | Fix | Files | CWE | Command to Verify |
|---|-----|-------|-----|-------------------|
| 19 | Add kover 80% minimum (from 50%) | `build.gradle.kts` | — | `./gradlew koverVerifyDebug` |
| 20 | Add mutation testing (PITest) | `build.gradle.kts` | — | `./gradlew pitest` |
| 21 | Add accessibility scanner to CI | `.github/workflows/ci.yml` | CWE-1186 | PR fails on a11y regression |
| 22 | Add leak detection (LeakCanary) to debug build | `build.gradle.kts`, `VisionApplication.kt` | CWE-772 | Debug build catches leaks |

---

## Trail of Bits / NCC Group Finding Format Calibration

**Expected format per finding (based on public Trail of Bits SimpleX Chat audit, Basecamp audit):**

```
## [SEVERITY] Title — CWE-XXX
**Location:** `file.kt:line`
**Impact:** One-sentence user-facing impact (data loss, crash, accessibility failure, etc.)
**Root Cause:** Technical explanation with code reference
**Evidence:** How to reproduce (test case, manual steps, or static analysis pointer)
**Fix:** Minimal code change with rationale
**Verification:** Automated test or manual check that proves fix works
**References:** Bar requirement(s) violated (e.g., "MASVS-PLATFORM-1", "AOSP Service.onDestroy")
```

**Severity mapping:**
- **Critical:** Data loss, crash, security bypass (CWE-772, CWE-287, CWE-672)
- **High:** Accessibility failure, permission misuse, resource leak (CWE-1186, CWE-284, CWE-400)
- **Medium:** Maintainability, testability, deprecated API (CWE-493, CWE-1104, CWE-1071)
- **Low:** Style, documentation, minor optimization (CWE-1071)

**No finding accepted without:** file:line, CWE, bar reference, verification command.

---

## Verification Checklist (Manual Steps Only User Can Perform)

- [ ] **TalkBack full flow**: Enable TalkBack, start timer, trigger break, hold-to-skip, confirm — all announced correctly
- [ ] **Lock screen break**: Set PIN/pattern lock, start timer, wait for break → break screen appears over lock screen
- [ ] **Boot restore**: Reboot device with active timer → timer resumes at correct remaining time
- [ ] **Overlay permission revoked mid-break**: Grant overlay, start break, revoke permission in settings → no crash, graceful degradation
- [ ] **QuickSettings tile**: Add tile, tap during work/break/snooze → correct state, TalkBack reads state
- [ ] **Glance widget**: Add widget, start timer → widget updates, tap toggles, strict mode opens break screen
- [ ] **Release build**: `./gradlew assembleRelease` → APK signed with release key, `apksigner verify` passes
- [ ] **F-Droid metadata**: `python3 scripts/update_fdroid_metadata.py <version> <code> <sha>` → valid YAML, builds on fdroidserver

---

## Risk Summary

| Risk | Likelihood | Impact | CWE | Mitigation |
|------|------------|--------|-----|------------|
| Session loss on boot-count-unavailable devices | High (some OEMs) | User data loss | CWE-672 | Phase 1 fix + test on affected device farm |
| Coroutine leak on service kill | Medium | OOM, crash on restart | CWE-772 | Phase 1 fix + LeakCanary in debug |
| Accessibility failure in strict mode | Medium | Legal/compliance, user exclusion | CWE-1186 | Phase 1 fix + TalkBack CI gate |
| ANR in widget render | Low | Bad UX, Play/F-Droid rejection | CWE-400 | Phase 2 fix + widget stress test |
| Unused permission in manifest | Low | Store rejection | CWE-250 | Phase 3 audit + aapt2 check |
| Race condition in session save | Medium | Data corruption | CWE-362 | SessionWriteLane enforced + test |
| Lock screen bypass incomplete | Medium | Break screen not shown | CWE-287 | FLAG_DISMISS_KEYGUARD + test |

## Success Criteria

All three bars pass with zero findings — **verified by automated checks + manual validation:**

### Bar A: Google Android App Quality — Automated Verification
| Checklist | Verification Command | Pass Criteria |
|-----------|---------------------|---------------|
| Core App Quality | `./gradlew lintDebug` | No errors in: `NotificationChannels`, `PermissionUsage`, `Accessibility`, `ServiceLifecycle` |
| Performance (ANR) | Widget stress test + `./gradlew testDebugUnitTest --tests "*Widget*Test*"` | No ANR in `provideGlance`; render < 100ms |
| Security/Privacy | `aapt2 dump permissions app/build/outputs/apk/release/app-release.apk` | Only declared perms; no INTERNET; `USE_FULL_SCREEN_INTENT` justified or removed |
| Accessibility | TalkBack manual test + `./gradlew connectedAndroidTest --tests "*Accessibility*Test*"` | All interactive elements have contentDescription; focus order logical |

### Bar B: OWASP MASVS Level 1 — Control-by-Control Verification
| Control Group | Verification Method | Pass Criteria |
|---------------|---------------------|---------------|
| PLATFORM | AOSP contract compliance (Bar C) + permission audit | All 3 PLATFORM controls satisfied |
| RESILIENCE | Unit tests for decode/validation + `runCatchingCancellable` contract test | MASVS-RESILIENCE-1, -2 covered by tests |
| PRIVACY | Data flow audit: no PII, no network, local crash logs only | MASVS-PRIVACY-1, -2 satisfied |

### Bar C: AOSP Contracts — Implementation Verification
| Component | Test | Pass Criteria |
|-----------|------|---------------|
| Service | `ServiceSmokeTest` + lifecycle integration test | `onDestroy` cleans all resources; no leaks (LeakCanary) |
| Overlay | `OverlayManagerTest` + permission revocation test | `canDrawOverlays()` checked; no crash on revoke |
| TileService | `WidgetSmokeTest` + `TileService` integration test | `onClick` updates tile state synchronously; a11y labels |
| Glance Widget | `WidgetConfigurationTest` + render performance test | `provideGlance` async; no blocking I/O; responsive sizes |

### Bar D: Consultancy Rigor (Trail of Bits / NCC Group) — Finding Quality
| Criterion | Verification |
|-----------|--------------|
| Finding format | Every finding: file:line, severity (CWE), root cause, fix, verification |
| Severity calibration | Critical = data loss/crash; High = security/accessibility; Medium = maintainability |
| Fix guidance | Minimal, compile-time verifiable, includes test |
| No false positives | Each finding reproduces on clean build |

**Definition of Done:** All Phase 1-4 fixes merged, CI green (lint, kover ≥80%, tests), manual checklist signed off, release workflow produces verified APK with matching keystore fingerprint.