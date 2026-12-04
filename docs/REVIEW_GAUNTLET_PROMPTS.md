# Gauntlet Loop Review Prompts for Vision 20-20-20

## Review Area 1: Architecture & Code Quality
**Bar**: Google Android Architecture Guide + "Guide to App Architecture" (official Android docs) + Kotlin Coroutines best practices. Fetch the actual guide pages and compare our patterns directly.

```
Review the VisionTimerEngine, VisionTimerService, VisionTimerStateHolder, PreferencesRepository, SessionStore, OverlayManager, NotificationHelper for architecture & code quality.

The bar is Google's official "Guide to App Architecture" (developer.android.com/topic/architecture) and "Kotlin Coroutines on Android" (developer.android.com/kotlin/coroutines). Fetch these pages and compare our patterns directly against them.

Break this into: engine purity & testability, service lifecycle correctness, StateFlow usage, DataStore patterns, error handling, coroutine scoping, separation of concerns, DI/manual wiring. For each piece, fan out a builder and a separate critic with fresh context. The critic opens the real Google guides, puts our code next to the recommended patterns blind with labels stripped, says which is better, and names the single biggest remaining gap. Then it goes back to the builder.

The critic should be a harsh critic. Praise is not useful. If ours does not win, it keeps going.

/loop on each piece until the critic picks ours blind. Do not stop before that.
Keep a live progress page updating as the work evolves.
Fan out subagents and ultracode.
```

## Review Area 2: Performance (CPU/GPU/RAM/Battery)
**Bar**: Android Vitals documentation + "Performance and Battery" guide (developer.android.com/topic/performance) + "RenderScript/GPU optimization" + Profiler best practices. Fetch these and compare.

```
Review VisionTimerService ticker, VisionTimerEngine tick logic, OverlayManager ComposeView, VisionGlanceWidget recomposition, NotificationHelper building, DataStore I/O, foreground service lifecycle for CPU/GPU/RAM/battery.

The bar is Android Vitals thresholds (ANR rate < 0.47%, stuck wake locks, excessive wakeups) and "Performance and Battery" guide on developer.android.com. Fetch the actual thresholds and best practices, compare our implementation directly.

Break this into: ticker efficiency (Handler vs AlarmManager), wake lock usage, ComposeView overhead in overlay, widget recomposition frequency, DataStore write amplification, foreground service memory footprint, bitmap/drawable allocations, coroutine dispatcher choices. For each piece, fan out a builder and a separate critic with fresh context. The critic runs the real Android profilers / reads the vitals docs, puts our metrics next to thresholds blind, says which is better, names the single biggest gap.

The critic should be a harsh critic. If ours does not win, it keeps going.
/loop on each piece until the critic picks ours blind.
Keep a live progress page updating.
Fan out subagents and ultracode.
```

## Review Area 3: Security & Privacy
**Bar**: OWASP Mobile Top 10 (2024) + Google Play Security Requirements + Android Security Best Practices (developer.android.com/topic/security). Fetch these and compare.

```
Review Vision 20-20-20 for security & privacy: no INTERNET permission enforcement, DataStore encryption, foreground service attack surface, overlay permission handling, notification content exposure, crash log file permissions, reproducible builds, signing key management, dependency scanning (CycloneDX), ProGuard/R8 rules, exported components, intent validation.

The bar is OWASP Mobile Top 10 2024 (owasp.org/www-project-mobile-top-10) and Google Play Security Requirements (play.google.com/console/about/developer-content-policy). Fetch both, compare our posture directly.

Break this into: network attack surface (zero), local data protection, IPC security (intent validation), permission minimization, overlay security, crash log exposure, supply chain (dependencies, signing), runtime hardening (R8, ProGuard). For each piece, fan out a builder and a separate critic. The critic reads OWASP/Play requirements, puts our controls next to the standard blind, says which is better, names the single biggest gap.

The critic should be a harsh critic. If ours does not win, it keeps going.
/loop on each piece until the critic picks ours blind.
Keep a live progress page updating.
Fan out subagents and ultracode.
```

## Review Area 4: Reliability, Testing & Observability
**Bar**: Android Testing Guide (developer.android.com/training/testing) + Testing Pyramid (Google Testing Blog) + Android Vitals monitoring. Fetch and compare.

```
Review unit tests (VisionTimerEngineTest, SessionStoreTest, PreferencesRepositoryTest), instrumented tests (ServiceSmokeTest, OverlaySmokeTest, WidgetSmokeTest), CI pipeline (ci.yml, instrumented.yml, codeql.yml, scorecard.yml), Kover coverage (50% min), crash logging (CrashLogWriter), StateFlow observability, SessionStore audit trail.

The bar is Android Testing Guide on developer.android.com and Google's Testing Pyramid (testing.googleblog.com). Fetch the actual recommendations for unit/integration/UI test ratios, coverage targets, flakiness handling, test doubles. Compare our test suite directly.

Break this into: engine test completeness (state transitions, edge cases), service restoration tests, overlay/widget smoke tests, CI gate effectiveness, coverage meaningfulness, crash log utility, observability gaps. For each piece, fan out a builder and a separate critic. The critic reads the testing guide, puts our tests next to recommendations blind, says which is better, names the single biggest gap.

The critic should be a harsh critic. If ours does not win, it keeps going.
/loop on each piece until the critic picks ours blind.
Keep a live progress page updating.
Fan out subagents and ultracode.
```

## Review Area 5: SDK Compatibility & Migration Readiness
**Bar**: Android 14/15 Behavior Changes (developer.android.com/about/versions/14/behavior-changes, /15/behavior-changes) + Migration guides for Foreground Service Types, AlarmManager, Notifications, Overlay permissions. Fetch and compare.

```
Review compileSdk=36, targetSdk=36, minSdk=26 for Android 14/15 compatibility: FOREGROUND_SERVICE_TYPE_HEALTH, exact alarms (SCHEDULE_EXACT_ALARM), notification runtime permission (POST_NOTIFICATIONS), full-screen intent permission (USE_FULL_SCREEN_INTENT), overlay permission changes, DataStore migration, BootReceiver restrictions, Quick Settings tile API changes, Glance API stability.

The bar is Android 14 and 15 Behavior Changes pages on developer.android.com. Fetch the actual breaking changes and migration guides. Compare our code directly.

Break this into: foreground service type migration, exact alarm scheduling, notification permission flow, full-screen intent gating, overlay permission handling, boot receiver changes, DataStore proto migration, tile/widget API deprecations. For each piece, fan out a builder and a separate critic. The critic reads the behavior changes, puts our code next to the migration guide blind, says which is better, names the single biggest gap.

The critic should be a harsh critic. If ours does not win, it keeps going.
/loop on each piece until the critic picks ours blind.
Keep a live progress page updating.
Fan out subagents and ultracode.
```

## Review Area 6: UI/UX Polish & Accessibility
**Bar**: Material Design 3 (m3.material.io) + WCAG 2.1 AA (w3.org/WAI/WCAG21/quickref/) + Android Accessibility Guide (developer.android.com/guide/topics/ui/accessibility). Fetch and compare.

```
Review MainScreen, BreakScreenContent, SettingsScreen, OverlayManager ComposeView, VisionGlanceWidget, notifications, tile for: Material 3 compliance (color roles, typography, shape, motion), WCAG 2.1 AA (contrast, touch targets, semantics, focus order, screen reader), RTL support, dynamic color, theme switching (OLED black), animation smoothness, error states, empty states.

The bar is Material Design 3 spec on m3.material.io and WCAG 2.1 AA quickref on w3.org. Fetch the actual specs (color contrast ratios, touch target sizes, motion guidelines). Compare our Compose UI directly.

Break this into: color system (OLED black contrast), typography scale, touch targets (48dp), semantics/labels for TalkBack, focus traversal, motion reduction (prefers-reduced-motion), RTL layout, theme switching correctness, widget/tile accessibility, notification accessibility. For each piece, fan out a builder and a separate critic. The critic reads M3/WCAG specs, puts our UI next to the spec blind, says which is better, names the single biggest gap.

The critic should be a harsh critic. If ours does not win, it keeps going.
/loop on each piece until the critic picks ours blind.
Keep a live progress page updating.
Fan out subagents and ultracode.
```

## Review Area 7: Build, Release & Supply Chain
**Bar**: SLSA Level 3 (slsa.dev) + GitHub Actions Security Hardening (docs.github.com/en/actions/security-guides) + F-Droid Build Requirements (docs.f-droid.org/Build_Metadata_Reference.html). Fetch and compare.

```
Review build.gradle.kts, libs.versions.toml, ci.yml, release.yml, codeql.yml, scorecard.yml, cyclonedxBom, ProGuard rules, signing workflow (keystore from secrets, apksigner verify, cosign, attestation), F-Droid metadata script, version.properties management, dependency pinning, reproducible builds.

The bar is SLSA Level 3 specification (slsa.dev/spec/v1.0/levels) and GitHub Actions Security Hardening guide. Fetch both, compare our pipeline directly.

Break this into: dependency pinning & verification, build reproducibility, provenance generation (cosign + attestation), signing key isolation, CI permission least-privilege (workflow vs job level), Scorecard gate, CodeQL configuration (no-build-cache), SBOM completeness, F-Droid metadata correctness, version bump automation. For each piece, fan out a builder and a separate critic. The critic reads SLSA/GHAS guides, puts our pipeline next to the standard blind, says which is better, names the single biggest gap.

The critic should be a harsh critic. If ours does not win, it keeps going.
/loop on each piece until the critic picks ours blind.
Keep a live progress page updating.
Fan out subagents and ultracode.
```