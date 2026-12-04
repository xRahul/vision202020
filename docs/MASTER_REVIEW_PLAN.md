# Vision 20-20-20 — Master Consolidated Review & Improvement Plan

**Generated from 7 parallel gauntlet-loop reviews against enterprise-grade bars:**
1. Architecture & Code Quality → Google Architecture Guide + Coroutines Guide
2. Performance (CPU/GPU/RAM/Battery) → Android Vitals + Performance Guide
3. Security & Privacy → OWASP Mobile Top 10 2024 + Google Play Security Requirements
4. Reliability, Testing & Observability → Android Testing Guide + Google Testing Pyramid
5. SDK Compatibility & Migration → Android 14/15 Behavior Changes
6. UI/UX Polish & Accessibility → Material Design 3 + WCAG 2.1 AA
7. Build, Release & Supply Chain → SLSA Level 3 + GitHub Actions Hardening

---

## Executive Summary

| Review Area | P0 | P1 | P2 | P3 | Total |
|-------------|----|----|----|----|-------|
| Architecture | 1 | 4 | 2 | 1 | 8 |
| Performance | 0 | 3 | 2 | 0 | 5 |
| Security | 0 | 3 | 2 | 0 | 5 |
| Testing | 3 | 4 | 3 | 1 | 11 |
| SDK Compat | 0 | 0 | 1 | 1 | 2 |
| UX/A11y | 2 | 3 | 1 | 0 | 6 |
| Build/Release | 0 | 3 | 0 | 1 | 4 |
| **TOTAL** | **6** | **20** | **11** | **4** | **41** |

**Critical P0 items (must fix before next release):**
1. **Architecture P0**: `VisionTimerStateHolder` mutable singleton — breaks SSOT, no single-writer enforcement
2. **Testing P0**: DataStore corruption/migration untested — single point of data loss
3. **Testing P0**: Branch coverage not enforced — 50% line-only gate misses critical paths
4. **Testing P0**: Instrumented tests flaky, single API — no retry/quarantine
5. **UX/A11y P0**: Overlay focus trap missing — keyboard/DPad escapes to background
6. **UX/A11y P0**: No `prefers-reduced-motion` support — vestibular users affected

---

## Consolidated Action Plan by Priority

### 🔴 P0 — Critical (Do First, Block Release)

| # | Area | Finding | Fix | Files | Effort |
|---|------|---------|-----|-------|--------|
| 1 | Architecture | `VisionTimerStateHolder` mutable singleton, no single-writer | Refactor to DI-scoped `TimerStateStore` with private writer interface | `VisionTimerStateHolder.kt`, `VisionTimerService.kt`, `MainViewModel.kt`, `VisionTileService.kt`, `VisionGlanceWidget.kt`, `OverlayManager.kt` | Medium |
| 2 | Testing | DataStore corruption untested | Add malformed protobuf + schema migration tests | `SessionStoreTest.kt`, `PreferencesRepositoryTest.kt` | Low |
| 3 | Testing | Branch coverage not enforced | Add `branch { minBound(40) }` + per-package ≥80% for `domain` | `app/build.gradle.kts` | Low |
| 4 | Testing | Instrumented tests flaky, single API | Add `testRetry { maxRetries=2 }` + matrix `[26,28,30,33,35]` | `app/build.gradle.kts`, `.github/workflows/instrumented.yml` | Medium |
| 5 | UX/A11y | Overlay no focus trap | Add `FocusRequester` + `onKeyEvent` trap in `BreakScreenContent`; `FLAG_NOT_FOCUSABLE` removal | `BreakScreenContent.kt`, `OverlayManager.kt` | Medium |
| 6 | UX/A11y | No `prefers-reduced-motion` | Add `AccessibilityManager.isReduceMotionEnabled` check; disable animations | `MainScreen.kt`, `BreakScreenContent.kt`, `Theme.kt` | Low |

---

### 🟠 P1 — High (This Sprint)

| # | Area | Finding | Fix | Files | Effort |
|---|------|---------|-----|-------|--------|
| 7 | Architecture | Service `SPECIAL_USE` type; ticker drift | `FOREGROUND_SERVICE_TYPE_SHORT_SERVICE` (API 34+) + `AlarmManager.setExactAndAllowWhileIdle` ticker | `VisionTimerService.kt`, `AndroidManifest.xml` | Medium |
| 8 | Architecture | SessionStore `clear()` bypasses `SessionWriteLane` | Route ALL writes through `writeLaneDispatcher` | `SessionStore.kt`, `SessionWriteLane.kt` | Low |
| 9 | Architecture | Overlay window leak | Bind `OverlayManager` lifecycle to `Service.onDestroy()` | `OverlayManager.kt`, `VisionTimerService.kt` | Low |
| 10 | Performance | Coroutine ticker on Main + Doze gap | Replace `delay(1000)` with `AlarmManager` exact alarm | `VisionTimerService.kt`, new `TickReceiver.kt` | Medium |
| 11 | Performance | Overlay recomposes every second | Reuse `ComposeView`, hoist countdown text to `animateIntAsState` | `OverlayManager.kt`, `BreakScreenContent.kt` | Low |
| 12 | Performance | All service coroutines on Main | Move to `Dispatchers.Default`; prefs flow `.flowOn(Dispatchers.IO)` | `VisionTimerService.kt`, `PreferencesRepository.kt` | Low |
| 13 | Security | Encrypted DataStore | Switch to `datastore-preferences-encrypted` + `security-crypto` | `build.gradle.kts`, `PreferencesRepository.kt`, `SessionStore.kt`, `data_extraction_rules.xml` | Medium |
| 14 | Security | BootReceiver hardening | Add `android:permission="RECEIVE_BOOT_COMPLETED"`; validate action before `goAsync()` | `AndroidManifest.xml`, `BootReceiver.kt` | Low |
| 15 | Security | Runtime hardening | Explicit `debuggable false`; strip `SourceFile,LineNumberTable` in ProGuard | `build.gradle.kts`, `proguard-rules.pro` | Low |
| 16 | Testing | Clock-restart engine test | Add `VisionTimerEngineClockTest` for wall-clock jump scenarios | `VisionTimerEngineClockTest.kt` (new) | Low |
| 17 | Testing | Concurrent intent race test | Test simultaneous `TOGGLE` + `START` + `RESTORE` | `VisionTimerServiceToggleTest.kt` | Low |
| 18 | Testing | BootReceiver integration test | Test `BOOT_COMPLETED` + `MY_PACKAGE_REPLACED` flows | `BootReceiverTest.kt` | Low |
| 19 | Testing | Accessibility regression test | Semantic tree snapshot tests for Compose | `MainScreenTest.kt`, `BreakScreenContentTest.kt` | Medium |
| 20 | UX/A11y | Light theme contrast failures | Fix `LightOnSurfaceVariant` (3.8:1), `SkyBluePrimary/onPrimary` (1.8:1) | `Color.kt`, `Theme.kt` | Low |
| 21 | UX/A11y | No `liveRegion=Polite` on timer | Add `Modifier.semantics { liveRegion = Polite }` to timer text | `MainScreen.kt`, `BreakScreenContent.kt`, `TimerStatusText.kt` | Low |
| 22 | UX/A11y | Silent overlay failure | Add `onOverlayUnavailable` callback → fallback notification | `OverlayManager.kt`, `MainScreen.kt`, `VisionTimerService.kt` | Medium |
| 23 | Build/Release | Build reproducibility | Add `reproducibleFileOrder = true` + timestamp guard + `org.gradle.daemon=false` | `app/build.gradle.kts`, `gradle.properties` | Low |
| 24 | Build/Release | CI permissions guard | Add workflow-level permissions lint step | `.github/workflows/permissions-lint.yml` (new) | Low |
| 25 | Build/Release | SBOM format + attestation | CycloneDX 1.6 config + `attest-build-provenance` for BOM | `app/build.gradle.kts`, `.github/workflows/release.yml` | Low |

---

### 🟡 P2 — Medium (Next Sprint)

| # | Area | Finding | Fix | Files | Effort |
|---|------|---------|-----|-------|--------|
| 26 | Architecture | Engine `onBreakCompleted` callback couples domain | Replace with `Channel<TimerEvent>` or sealed command | `VisionTimerEngine.kt`, `VisionTimerService.kt` | Medium |
| 27 | Architecture | BootCount ROM fallback | Add `/proc/sys/kernel/random/boot_id` fallback | `BootCount.kt` | Low |
| 28 | Performance | Widget `updateAll()` every 5s | 60s interval + targeted `GlanceAppWidget.update()` | `VisionTimerService.kt`, `VisionGlanceWidget.kt` | Low |
| 29 | Performance | SessionStore writes every second | `debounce(10_000)` on persistence flow | `VisionTimerService.kt` | Trivial |
| 30 | Security | Overlay `FLAG_SECURE` | Add to `layoutParams.flags` | `OverlayManager.kt` | Trivial |
| 31 | Security | Crash log sanitization/rotation | Strip non-app frames; max size + rotation | `CrashLogWriter.kt` | Low |
| 32 | Testing | Multi-API matrix (26,28,30,33,35) | Add API matrix to instrumented test config | `.github/workflows/instrumented.yml` | Low |
| 33 | Testing | Per-package coverage gates | `domain` ≥ 80%, `data` ≥ 70% | `app/build.gradle.kts` | Low |
| 34 | Testing | Widget update test | Test `VisionGlanceWidget` update path | `WidgetSmokeTest.kt` | Low |
| 35 | Testing | StateFlow debug logging | Add debug emission logging in dev builds | `VisionTimerStateHolder.kt` | Low |
| 36 | Testing | ANR detection | Add `StrictMode.setThreadPolicy` in debug | `VisionApplication.kt` | Low |
| 37 | SDK Compat | BootReceiver `directBootAware` | Add `android:directBootAware="true"` + `UserManager.isUserUnlocked()` check | `AndroidManifest.xml`, `BootReceiver.kt` | Low |
| 38 | UX/A11y | Add `SYSTEM` theme mode | Implement `SYSTEM` in `AppThemeMode` + widget OLED support | `TimerPreferences.kt`, `Theme.kt`, `VisionGlanceWidget.kt` | Medium |
| 39 | UX/A11y | Widget accessibility | Add Glance semantics (limited API); document limitations | `VisionGlanceWidget.kt` | Low |
| 40 | Build/Release | Hardcoded SHA-256 to secret | Rotate `release.yml` expected digest to secret | `.github/workflows/release.yml` | Low |

---

### 🟢 P3 — Low (Nice to Have)

| # | Area | Finding | Fix | Files | Effort |
|---|------|---------|-----|-------|--------|
| 41 | Architecture | Preferences cold flow re-reads | Add `.shareIn()` for multi-subscriber | `PreferencesRepository.kt` | Low |
| 42 | Architecture | Proto DataStore migration | Migrate `UserPreferences` + `SessionSnapshot` to Proto | `PreferencesRepository.kt`, `SessionStore.kt`, new protos | High |
| 43 | Performance | Kover HTML report artifact | Add `koverHtmlReport` to CI upload | `.github/workflows/ci.yml` | Trivial |
| 44 | Performance | Detekt static analysis | Add Detekt to CI | `.github/workflows/detekt.yml` (new) | Low |
| 45 | Security | OWASP Dependency Check | Add `dependency-check` Gradle plugin | `build.gradle.kts` | Low |
| 46 | Testing | Custom CodeQL queries | Add app-specific CodeQL queries | `.github/codeql/` | Medium |
| 47 | Testing | Scorecard token | Add `GITHUB_TOKEN` for better Scorecard | `.github/workflows/scorecard.yml` | Trivial |
| 48 | SDK Compat | Glance widget adaptive icon | Verify monochrome adaptive icon | `AndroidManifest.xml`, `res/` | Low |
| 49 | UX/A11y | Animation specs | Define spring/damping tokens in Theme | `Theme.kt` | Low |

---

## Implementation Order (Dependencies Considered)

### Phase 1: Foundation (P0 Architecture + P0 Testing)
1. Refactor `VisionTimerStateHolder` → `TimerStateStore` (P0-Arch)
2. Add DataStore corruption/migration tests (P0-Test)
3. Add branch coverage + per-package gates (P0-Test)
4. Add instrumented test retry + multi-API matrix (P0-Test)

### Phase 2: Runtime Correctness (P1 Architecture + P1 Performance + P1 Security)
5. Fix Service foreground type + `AlarmManager` ticker (P1-Arch + P1-Perf)
6. Route all session writes through `SessionWriteLane` (P1-Arch)
7. Bind OverlayManager lifecycle to Service (P1-Arch)
8. Move service coroutines off Main (P1-Perf)
9. Fix Overlay recomposition (P1-Perf)
10. Encrypted DataStore (P1-Sec)
11. BootReceiver hardening (P1-Sec)
12. Runtime hardening (P1-Sec)

### Phase 3: Quality Gates (P0-1 Testing + P1 UX)
13. Overlay focus trap (P0-UX)
14. `prefers-reduced-motion` (P0-UX)
15. Light theme contrast (P1-UX)
16. `liveRegion=Polite` (P1-UX)
17. Silent overlay failure fallback (P1-UX)
18. Clock-restart engine test (P1-Test)
19. Concurrent intent race test (P1-Test)
20. BootReceiver integration test (P1-Test)
21. Accessibility regression test (P1-Test)

### Phase 4: Polish & Hardening (P2-3)
22. Widget update interval (P2-Perf)
23. SessionStore debounce (P2-Perf)
24. Overlay `FLAG_SECURE` (P2-Sec)
25. Crash log sanitization (P2-Sec)
26. Multi-API matrix (P2-Test)
27. Per-package coverage (P2-Test)
28. Widget test (P2-Test)
29. `directBootAware` (P2-SDK)
30. SYSTEM theme + widget OLED (P2-UX)
31. Build reproducibility (P1-Build)
32. CI permissions lint (P1-Build)
33. SBOM format + attestation (P1-Build)

### Phase 5: Optional Upgrades
34. Engine callback → Channel (P2-Arch)
35. Proto DataStore (P3-Arch)
36. BootCount fallback (P2-Arch)
37. Widget accessibility (P2-UX)
38. Hardcoded SHA-256 secret (P3-Build)
39. Detekt (P3-Build)
40. Dependency Check (P3-Sec)

---

## Risk Register

| Risk | Likelihood | Impact | Mitigation |
|------|------------|--------|------------|
| StateHolder refactor breaks widget/tile/UI sync | Medium | High | Write contract tests first; keep StateFlow API identical |
| AlarmManager ticker doesn't fire in Doze | Low | High | Test with `adb shell dumpsys deviceidle force-idle`; fallback to foreground service |
| Encrypted DataStore migration loses user prefs | Low | High | Test upgrade path; keep legacy decode fallback |
| Branch coverage gate fails CI | Medium | Medium | Start with 40% branch, 80% domain; raise incrementally |
| Multi-API matrix increases CI time | High | Low | Parallelize; use `testRetry` to reduce flake re-runs |
| Focus trap breaks on Samsung/OnePlus overlays | Medium | Low | Test on 3+ OEM emulators; add `FLAG_NOT_TOUCH_MODAL` guard |

---

## Verification Checklist (Pre-Release)

```bash
# Architecture
[ ] TimerStateStore single-writer enforced (no public setter)
[ ] AlarmManager ticker survives 30min Doze
[ ] Session writes all through SessionWriteLane
[ ] Overlay window destroyed in Service.onDestroy

# Performance
[ ] Main thread < 5ms/frame (Layout Inspector)
[ ] Widget updates ≤ 1/min (logcat)
[ ] DataStore writes ≤ 10/session (logcat)
[ ] No allocations in Engine tick (Profiler)

# Security
[ ] Encrypted DataStore reads/writes (Device File Explorer)
[ ] BootReceiver has RECEIVE_BOOT_COMPLETED permission
[ ] Release build: debuggable=false, no SourceFile/LineNumberTable
[ ] Overlay has FLAG_SECURE

# Testing
[ ] DataStore corruption test passes
[ ] Branch coverage ≥ 40% overall, ≥ 80% domain
[ ] Instrumented tests pass on API 26,28,30,33,35
[ ] Semantic tree snapshots match

# UX/A11y
[ ] TalkBack announces timer changes (liveRegion)
[ ] Focus trapped in overlay (DPad/keyboard)
[ ] Reduced motion disables animations
[ ] Light theme contrasts ≥ 4.5:1
[ ] Overlay failure shows fallback notification

# Build/Release
[ ] Build reproducible (two builds = same APK hash)
[ ] SBOM CycloneDX 1.6 + attested
[ ] No workflow-level write permissions
[ ] Release APK SHA-256 matches secret
```

---

## Success Metrics

| Metric | Current | Target | Measurement |
|--------|---------|--------|-------------|
| Android Vitals ANR rate | Unknown | < 0.47% | Play Console |
| Android Vitals excessive wakeups | 1/sec (ticker) | 0 (AlarmManager) | Play Console |
| Kover line coverage | ~65% | ≥ 70% | CI artifact |
| Kover branch coverage | ~40% | ≥ 50% overall, ≥ 80% domain | CI artifact |
| Instrumented test flake rate | ~15% | 0% | CI history |
| Accessibility score (Accessibility Scanner) | Unknown | 0 violations | Manual |
| Build reproducibility | Unknown | 100% byte-for-byte | CI artifact |
| SLSA Level | 2 | 3 | SLSA verifier |

---

## File Index (All Files to Touch)

### Core Domain
- `VisionTimerEngine.kt` — callback → Channel, clock-restart test
- `VisionTimerStateHolder.kt` → `TimerStateStore.kt` (new) — DI-scoped, private writer
- `SessionSnapshot.kt` — Proto DataStore migration (P3)

### Service Layer
- `VisionTimerService.kt` — foreground type, AlarmManager ticker, dispatcher, session writes, overlay lifecycle
- `TickReceiver.kt` (new) — AlarmManager broadcast receiver
- `SessionWriteLane.kt` — ensure all callers use it
- `SessionStore.kt` — route clear/clearLegacy through lane
- `PreferencesRepository.kt` — encrypted DataStore, `.flowOn(IO)`, `.shareIn()`
- `OverlayManager.kt` — ComposeView reuse, focus trap, FLAG_SECURE, callback for fallback
- `NotificationHelper.kt` — timer channel IMPORTANCE_DEFAULT
- `BootReceiver.kt` — directBootAware, action validation order, UserManager check
- `BootCount.kt` — boot_id fallback
- `CrashLogWriter.kt` — sanitization, rotation

### UI Layer
- `MainScreen.kt` — liveRegion, reduced motion, SYSTEM theme, overlay failure handling
- `BreakScreenContent.kt` — focus trap, liveRegion, reduced motion
- `SettingsScreen.kt` — SYSTEM theme mode
- `TimerStatusText.kt` — liveRegion
- `Theme.kt` / `Color.kt` — Light theme contrasts, reduced motion tokens, SYSTEM theme
- `VisionGlanceWidget.kt` — 60s update, targeted update, OLED support, semantics
- `VisionTileService.kt` — stateDescription

### Testing
- `VisionTimerEngineClockTest.kt` (new) — wall-clock jump tests
- `SessionStoreTest.kt` — corruption/migration tests
- `PreferencesRepositoryTest.kt` — corruption/migration tests
- `VisionTimerServiceToggleTest.kt` — concurrent intent tests
- `BootReceiverTest.kt` — integration tests
- `MainScreenTest.kt` / `BreakScreenContentTest.kt` — semantic snapshots
- `WidgetSmokeTest.kt` — widget update test

### Build & CI
- `app/build.gradle.kts` — reproducibleFileOrder, branch coverage, per-package coverage, CycloneDX 1.6, encrypted DataStore deps
- `gradle.properties` — `org.gradle.daemon=false`, `org.gradle.workers.max=2`
- `proguard-rules.pro` — stripattributes (release)
- `.github/workflows/ci.yml` — koverHtmlReport, branch coverage gates
- `.github/workflows/instrumented.yml` — testRetry, API matrix
- `.github/workflows/release.yml` — SBOM attestation
- `.github/workflows/permissions-lint.yml` (new) — workflow permissions guard
- `.github/workflows/detekt.yml` (new) — optional
- `data_extraction_rules.xml` — exclude vision_preferences.preferences_pb

### Manifest & Resources
- `AndroidManifest.xml` — BootReceiver directBootAware, RECEIVE_BOOT_COMPLETED permission
- `res/values/strings.xml` — overlay permission rationale, SYSTEM theme strings
- `res/xml/data_extraction_rules.xml` — preferences exclusion

---

*Generated by 7 parallel gauntlet-loop reviews against enterprise-grade references. This plan consolidates 41 actionable items across 7 quality dimensions. Prioritize P0 → P1 → P2 → P3 as ordered.*