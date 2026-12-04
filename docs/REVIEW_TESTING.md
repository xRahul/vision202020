# Vision 20-20-20 Testing & Observability Review

**Against:** Android Testing Guide (developer.android.com/training/testing) + Google Testing Pyramid (testing.googleblog.com)

---

## Executive Summary

| Area | Verdict | Biggest Gap | Priority |
|------|---------|-------------|----------|
| 1. Engine Unit Tests | **PASS** | No clock-restart mutation tests | P1 |
| 2. Service Tests | **PASS** | No concurrent intent race tests | P1 |
| 3. Data Layer Tests | **CONCERN** | No DataStore corruption/migration tests | P0 |
| 4. UI Tests | **CONCERN** | No accessibility regression, no semantic tree assertions | P1 |
| 5. Instrumented Tests | **CONCERN** | AVD flakiness; no retry/quarantine | P0 |
| 6. CI Pipeline | **PASS** | No `koverHtmlReportDebug` artifact; `koverVerifyDebug` is line-only | P2 |
| 7. Coverage | **CONCERN** | 50% line-only; branch coverage missing; critical paths not explicitly gated | P0 |
| 8. Observability | **PASS** | No StateFlow debug logging in release; CrashLogWriter untested for concurrent writes | P2 |
| 9. CodeQL | **PASS** | Uses `--no-build-cache` correctly; Java/Kotlin matrix present | P2 |
| 10. Scorecard | **CONCERN** | Job-level permissions too broad (`actions: read`); SARIF upload needs `security-events: write` | P1 |

---

## 1. Engine Unit Tests (`VisionTimerEngineTest.kt`, `VisionTimerEngineClockTest.kt`, `VisionTimerStateHolderTest.kt`)

**Verdict: PASS**

### Strengths
- **FakeTimeSource** is clean, deterministic, and used consistently across all engine tests
- All state transitions covered: Idle → Working → RestBreak → Working (cycle), Snooze, Manual Stop, Natural Break
- Edge cases tested: preference change mid-session (`testDurationReductionTriggersImmediateBreak`), screen-off/on during break, screen-off under/over natural-break threshold, restored screen-off pause, snoozed with natural break
- `VisionTimerEngineDefaultClockTest` proves deadlines live on `elapsedRealtime` (monotonic), not wall clock — critical for Doze correctness
- `VisionTimerStateHolderTest` verifies StateFlow propagation with `StandardTestDispatcher`

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| No test for **clock restart** (process death → restore with `bootCount` mismatch) | Add test: `restore(SessionSnapshot)` with `bootCount != current`, verify rejection | P1 |
| No test for **concurrent `tickSecond()` + `updatePreferences()`** | Add test with `runTest` + coroutine race | P1 |
| `FakeTimeSource` not parameterized for leap-second / NTP jump simulation | Extend `FakeTimeSource` with `setWallClockOffset()`; add test asserting monotonic deadline unchanged | P2 |

---

## 2. Service Tests (`VisionTimerService*Test.kt`)

**Verdict: PASS**

### Strengths
- **Restore flow** thoroughly tested: happy path, STOP during restore, PAUSE during restore, PAUSE with nothing to restore
- **Break delivery** tested for keyguard-locked (full-screen notification) vs unlocked (overlay swap), `onUserPresent` hook, deduplication (`breakAlertPostedOncePerBreak`)
- **Toggle** tests cover start/stop, pause/resume, triggerBreak/completeBreak
- Robolectric + `shadowOf(Looper).idle()` pattern correctly pumps async DataStore I/O
- `CompletableDeferred` gate pattern for testing async restore loading is excellent

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **No concurrent intent race tests** — e.g., `ACTION_START` + `ACTION_TRIGGER_BREAK` simultaneously | Add test: fire two intents in same `startCommand` batch, verify single break | P1 |
| **No test for `onTaskRemoved` / `START_STICKY` behavior** | Add test: `service.onTaskRemoved(rootIntent)`, verify restart with restored session | P1 |
| `NotificationHelper` format tests only test formatting, not channel importance / vibration pattern | Extend `NotificationHelperFormatTimeTest` with channel config assertions | P2 |
| `BootReceiverTest` only tests boot count increment; no test for **restore-after-reboot** integration | Add integration test: `BootReceiver.onReceive` → `VisionTimerService` restore | P1 |

---

## 3. Data Layer Tests (`SessionStoreTest.kt`, `PreferencesRepositoryTest.kt`, `SessionStoreWiringTest.kt`)

**Verdict: CONCERN**

### Strengths
- `SessionStoreTest` covers: null load, round-trip, clear, legacy key cleanup, `isResumable` logic, **boot-count rejection**, unknown boot with future/past deadline/screen-off — excellent clock-restart coverage
- `PreferencesRepositoryTest` covers defaults, updates, clamping on write **and** read
- `SessionStoreWiringTest` proves dedicated DataStore file isolation (not polluting main preferences)

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **No DataStore corruption test** — malformed protobuf, partial write, disk full | Add test: `dataStore.edit { corruptProto() }` → `store.load()` must not crash, must return null | P0 |
| **No migration test** — schema change (e.g., new field in `SessionSnapshot`) | Add test: save v1 snapshot → upgrade code → load v2, verify defaults for new fields | P0 |
| **No concurrent save/load race test** | Add test: `launch { repeat(100) { store.save(...) } }` + `launch { repeat(100) { store.load(...) } }` | P1 |
| `PreferencesRepository` has no test for **listener ordering** (flow vs direct read) | Add test: `preferencesFlow.first()` vs `dataStore.data.first()` consistency | P2 |

---

## 4. UI Tests (`MainScreenTest.kt`, `BreakScreenContentTest.kt`, `BreakActivityTest.kt`)

**Verdict: CONCERN**

### Strengths
- Compose `createComposeRule()` with Robolectric — correct for unit-speed UI tests
- Portrait/landscape configs tested (`@Config(qualifiers = "w392dp-h800dp-port")`)
- Callback invocation verified (`onStart`, `onPause`, `onSkip`, `onSnooze`)
- **Accessibility**: `strictSkipHasAccessibilityAction` tests custom action + pane title; `countdownIsPoliteLiveRegion` tests `LiveRegionMode.Polite` and 5-second bucketing — strong a11y coverage
- `BreakActivityTest` verifies `FLAG_KEEP_SCREEN_ON` and animation disable for test stability

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **No semantic tree snapshot testing** — regressions in content descriptions, roles, headings undetected | Add `composeTestRule.onRoot().captureToImage()` + Golden file test (or `assertEquals(expectedSemantics, actual)`) | P1 |
| **No large-font / high-contrast / RTL tests** | Add `@Config(fontScale = 2.0f)`, `@Config(uiMode = Configuration.UI_MODE_NIGHT_YES)`, `@Config(layoutDirection = LAYOUT_DIRECTION_RTL)` tests | P1 |
| **No test for `MainScreen` state-driven rendering** (Working vs RestBreak vs Snoozed vs Idle) — only Idle and Working tested | Add tests for each `TimerStatus` variant | P1 |
| `MainScreenTest` uses hardcoded strings (`"Vision 20-20-20"`) — brittle to string changes | Extract string resources; test via `stringResource(R.string.app_name)` | P2 |

---

## 5. Instrumented Tests (`ServiceSmokeTest.kt`, `OverlaySmokeTest.kt`, `WidgetSmokeTest.kt`)

**Verdict: CONCERN**

### Strengths
- Real AVD (API 35, Google APIs, x86_64) with `reactivecircus/android-emulator-runner`
- AVD snapshot caching for speed
- `GrantPermissionRule` for `POST_NOTIFICATIONS`, `appops set SYSTEM_ALERT_WINDOW allow`
- `UiDevice` / `UiAutomator` for overlay verification — correct for system UI
- `SmokeSupport.waitFor` polling with timeout — handles async UI

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **No retry / quarantine for flaky tests** — single `|| ./gradlew connectedDebugAndroidTest` retry is insufficient | Add Gradle `testRetry { maxRetries = 2; maxFailures = 5 }` in `android { testOptions { execution 'ANDROIDX_TEST_ORCHESTRATOR' } }` + Flaky Test Dashboard | P0 |
| **Single API level (35)** — no coverage for minSdk 26, 28, 30, 33 behavior differences (Doze, notification channels, overlay permission) | Add matrix: `api-level: [26, 28, 30, 33, 35]` in `instrumented.yml` | P0 |
| **No test for widget update flow** — `WidgetSmokeTest` only checks provider registration | Add test: `AppWidgetManager.updateAppWidget` → verify `RemoteViews` content | P1 |
| `OverlaySmokeTest` assumes `wm dismiss-keyguard` works — flaky on CI | Replace with `UiDevice.executeShellCommand("input keyevent KEYCODE_WAKEUP")` + `waitForIdle` | P1 |
| **No screenshot capture on failure** for visual debugging | Add `device.takeScreenshot()` in `@After` on failure | P2 |

---

## 6. CI Pipeline (`.github/workflows/ci.yml`, `instrumented.yml`)

**Verdict: PASS**

### Strengths
- `spotlessCheck` + `testDebugUnitTest` + `koverXmlReportDebug` + `koverVerifyDebug` + `lintDebug` (with `warningsAsErrors=true`) + `assembleDebug` + `assembleRelease` + `cyclonedxBom` — comprehensive gate
- SARIF upload for lint (`android-lint` category)
- Kover XML artifact uploaded
- Concurrency cancellation (`cancel-in-progress: true`)
- `instrumented.yml` triggers on app/gradle changes only — smart path filtering

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **No `koverHtmlReportDebug` artifact** — HTML report not uploaded, only XML | Add `koverHtmlReportDebug` to CI; upload `app/build/reports/kover/html` as artifact | P2 |
| `koverVerifyDebug` only enforces **line coverage ≥ 50%** — branch coverage not gated | Add `branch { minBound(40) }` to `kover { verify { rule { branch { minBound(40) } } } }` | P1 |
| **No `detekt` / static analysis** beyond lint | Add `detekt` task; fail on warnings | P2 |
| **No dependency vulnerability scan** (OWASP Dependency Check / `gradle-dependency-scan`) | Add `dependency-check` job | P2 |

---

## 7. Coverage (Kover)

**Verdict: CONCERN**

### Current State
- `kover { reports { variant("debug") { xml { onCheck=false } verify { rule { minBound(50) } } } } }`
- **Line coverage only** (default). Branch coverage not measured.
- 50% line threshold is low for a safety-critical timer app.

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **Branch coverage not enforced** — `if/else` paths in `VisionTimerEngine.updatePreferences`, `onScreenOn`, `SessionStore.load` unchecked | Enable branch coverage: `kover { verify { rule { branch { minBound(40) } } } }` | P0 |
| **No critical-path coverage gates** — `VisionTimerEngine`, `SessionStore`, `VisionTimerService` should have higher thresholds | Per-package verification: `kover { verify { rule { includes = ["**/domain/**"]; minBound(80) } } }` | P0 |
| **No coverage report in PR comments** — developers can't see delta | Add `koverHtmlReportDebug` + GitHub Action to comment PR with coverage diff | P1 |
| **Instrumented test coverage not merged** — `connectedDebugAndroidTest` coverage excluded | Add `kover { androidInstrumented = true }` + merge `connectedDebugAndroidTest` coverage | P1 |

---

## 8. Observability

**Verdict: PASS**

### Strengths
- **`CrashLogWriter`**: Writes last uncaught exception to app-private storage (`files/crash-logs/last-crash.txt`), atomic temp-file rename, no network, no third-party SDK — **privacy-first by design**
- **StateFlow** (`VisionTimerStateHolder.state`, `OverlayManager.strictModeState`) — observable for debug
- **`SessionStore` audit trail**: every save/load includes `bootCount`, `screenOffAtMs`, `isSessionActive` — reconstructable session history
- **No external telemetry** — aligns with "no network, no upload" principle

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **No StateFlow debug logging in release** — `state.value` changes invisible in production | Add `BuildConfig.DEBUG` guarded `.onEach { Timber.d("State: $it") }.launchIn(scope)` for key StateFlows | P2 |
| `CrashLogWriter` **concurrent write safety untested** — two threads calling `write()` simultaneously | Add test: `launch { repeat(100) { CrashLogWriter.write(...) } }` — verify no corruption, last write wins | P1 |
| **No ANR / freeze detection** — timer tick jank not observable | Add `StrictMode.setThreadPolicy` + `BlockCanary`-style watchdog in debug | P2 |
| **No structured logging for session lifecycle** (start/pause/resume/break/complete) | Add `Timber` + `SessionEvent` sealed class; log to crash-log file on crash | P2 |

---

## 9. CodeQL (`.github/workflows/codeql.yml`)

**Verdict: PASS**

### Strengths
- **`--no-build-cache`** used correctly: `./gradlew assembleDebug -x lint -x test --no-build-cache` — ensures Java extractor sees compilation
- **Language matrix**: `java-kotlin` covers both
- **Scheduled weekly** (`cron: '23 4 * * 1'`) + push/PR
- `build-mode: manual` — correct for Gradle projects
- SARIF upload with `category: "/language:${{ matrix.language }}"`

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **No `codeql-action/analyze` `output: results.sarif` artifact retention** — only uploaded to GitHub Security tab | Add `actions/upload-artifact` for SARIF (retention 30 days) | P2 |
| **No custom queries** for Android-specific patterns (e.g., `BroadcastReceiver` export, `WebView` JS interface) | Add `queries: +security-and-quality, +android-specific` in `init` step | P2 |

---

## 10. Scorecard (`.github/workflows/scorecard.yml`)

**Verdict: CONCERN**

### Strengths
- Runs on schedule (weekly), push, dispatch, branch protection rule
- SARIF output + upload to CodeQL + artifact retention (5 days)
- `ossf/scorecard-action@v2.4.3` — current

### Gaps
| Gap | Fix | Priority |
|-----|-----|----------|
| **Job permissions too broad**: `actions: read`, `contents: read`, `id-token: write`, `security-events: write` — `actions: read` not needed | Remove `actions: read`; keep only `contents: read`, `id-token: write`, `security-events: write` | P1 |
| **No `publish_results: true` gating** — results published even on failed run | Add `if: success()` to upload steps | P2 |
| **No `SCORECARD_TOKEN` for higher rate limits** — may hit GitHub API limits on large repos | Add `GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}` (already implicit) — fine for this repo size | P3 |

---

## Priority Matrix

| P0 (Do Now) | P1 (This Sprint) | P2 (Next Sprint) | P3 (Nice) |
|-------------|------------------|------------------|-----------|
| DataStore corruption test | Clock-restart engine test | koverHtmlReport artifact | Scorecard token |
| DataStore migration test | Concurrent intent race test | Branch coverage gate | Detekt |
| Instrumented test retry/quarantine | BootReceiver integration test | Per-package coverage gates | Custom CodeQL queries |
| Multi-API matrix (26,28,30,33,35) | Accessibility regression test | CrashLogWriter concurrent test | |
| Critical-path coverage ≥ 80% | Widget update test | StateFlow debug logging | |
| | Overlay test flakiness fix | ANR detection | |

---

## Google Testing Pyramid Alignment

```
                    ╔════════════════╗
                    │   E2E / UI     │  ← 3 instrumented tests (Service, Overlay, Widget)
                    │  (Instrumented)│     GAP: flaky, single API, no retry
                    ╚════════════════╝
           ╔══════════════════════════════╗
           │     Integration Tests      │  ← Service restore/break/toggle (Robolectric)
           │  (Service, DataStore)      │     GOOD: async I/O, restore flows
           ╚══════════════════════════════╝
╔════════════════════════════════════════════════════════════╗
│                    Unit Tests (70%+)                         │
│  Engine (30), StateHolder (6), SessionStore (11),         │  ← STRONG: FakeTime, boot-count, edge cases
│  Preferences (5), Overlay (5), CrashLog (2), UI (12)       │     GAP: corruption, migration, semantic snapshots
╚════════════════════════════════════════════════════════════╝
```

**Ratio**: ~75 unit + 15 integration + 3 instrumented = **93 tests** — good pyramid shape.

---

## Android Testing Guide Compliance

| Guide Section | Status | Notes |
|---------------|--------|-------|
| **Unit tests** (JUnit, Robolectric, fake dependencies) | ✅ | `FakeTimeSource`, `mockk`, `StandardTestDispatcher` |
| **Integration tests** (DataStore, Service, BroadcastReceiver) | ✅ | Robolectric + real DataStore |
| **UI tests** (Compose Testing, Espresso) | ⚠️ | Compose tests exist; no Espresso for Activity/Fragment |
| **Instrumented tests** (AVD, UiAutomator) | ⚠️ | Exists but flaky, single API |
| **Test doubles** (Fakes > Mocks) | ✅ | `FakeTimeSource`, real DataStore in tests |
| **Testable architecture** (DI, separation) | ✅ | `timeProvider` lambda, `SessionStore` interface |
| **Continuous integration** | ✅ | GitHub Actions with spotless, lint, kover, instrumented |
| **Code coverage** | ⚠️ | Line-only, 50% threshold low |
| **Flaky test management** | ❌ | No quarantine, no retry policy |
| **Accessibility testing** | ⚠️ | Partial (live region, custom action); no regression suite |

---

## Recommended Immediate Actions (P0)

1. **Add DataStore corruption + migration tests** — highest risk for data loss
2. **Enable branch coverage + per-package gates** — `VisionTimerEngine` ≥ 80%
3. **Add instrumented test retry + multi-API matrix** — eliminates flaky CI failures
4. **Add semantic tree snapshot tests for Compose** — catches a11y regressions

---

*Generated by Gauntlet-Loop Review against Android Testing Guide + Google Testing Pyramid*