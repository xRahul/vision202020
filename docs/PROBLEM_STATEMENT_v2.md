## Problem Statement

Android background execution limits (Doze, App Standby, battery optimization) and wall-clock timing (`System.currentTimeMillis()`) make it impossible to deliver a 20-20-20 break timer that fires reliably every 20 minutes without network permissions, ads, or proprietary services. Existing Play Store and FOSS timers miss breaks, drift under NTP/timezone changes, lose state on reboot, and require `INTERNET` permission — resulting in near-zero adherence for knowledge workers spending 8–12+ hours daily on screens.

## Details

The 20-20-20 rule (every 20 minutes, look 20 feet away for 20 seconds) is commonly recommended to reduce digital eye strain, dry eye, and accommodation spasm, though evidence for the exact timing is limited. Android 8–15 (API 26–35) progressively tightens background execution: `CountDownTimer`, `Handler`, `AlarmManager.setExact()`, and `WorkManager` periodic work are deferred or stopped under Doze and App Standby. A 20-minute interval cannot rely on maintenance windows. `elapsedRealtime()` resets to zero on boot; wall-clock time stretches or shrinks silently during NTP sync, manual time changes, timezone shifts, and daylight-saving transitions. `SYSTEM_ALERT_WINDOW` overlay permission is granted via Settings intent and revocable at any time. Per-boot persistence requires handling `BOOT_COMPLETED` and `ACTION_MY_PACKAGE_REPLACED`. F-Droid distribution demands reproducible, deterministic builds without `INTERNET` permission, pinned dependencies, and hermetic Gradle. A single universal APK must support arm64-v8a, armeabi-v7a, x86, x86_64 without dynamic feature modules.

## Goals

- **Zero-network guarantee**: `android.permission.INTERNET` absent from manifest; no analytics, crash reporting, or update checks.
- **Deadline-driven monotonic timing**: Every interval computes an absolute `elapsedRealtime()` deadline at start; foreground service ticker wakes every second; missed ticks detected by comparing `now` to deadline — intervals never stretch.
- **Foreground service lifecycle**: Service starts on user action, boot, or package replace; holds `WAKE_LOCK` only for ticker callback; notification shows live countdown (low priority) and break alert (high priority, full-screen intent).
- **Strict enforcement mode**: Break skip requires hold-to-confirm on `SYSTEM_ALERT_WINDOW` overlay (or full-screen `BreakActivity` fallback); notification actions cannot skip.
- **Per-boot session persistence**: `DataStoreSessionStore` (the `SessionRepository` adapter) snapshots `TimerStatus` v3 + `bootCount` + `screenOffAtMs` to DataStore; restore validates snapshot freshness with exact future-anchor bounds and discards on boot-count mismatch or `screenOffAtMs > now`.
- **Quick Settings tile + Glance widget**: Tile toggles start/pause/stop; widget shows live countdown; both read `StateFlow` from the app-scoped `TimerStateStore` (`AppContainer`) through shared `TimerPresentation`/`BreakActionPolicy` — no IPC latency.
- **Reproducible, universal APK**: Gradle configured for deterministic builds (`buildConfigField` timestamps disabled, `reproducibleFileOrder`, pinned `gradle/libs.versions.toml`); signed with v1/v2/v3/v4 schemes; F-Droid metadata scripted and pinned to commit hash.
- **GPL-3.0-or-later compliance**: All dependencies license-compatible; no proprietary blobs; source builds on F-Droid CI.

## Non-Goals

- Cloud sync, multi-device, accounts, telemetry, analytics, ads, in-app purchases.
- Pomodoro, custom interval chains, or non-20-20-20 presets (extension point exists, not in v1).
- Wear OS, Android Auto, TV (extension points documented).
- Accessibility-service-based gaze detection (future enforcement mode).

## Alternatives Considered

| Approach | Why It Fails |
|----------|--------------|
| Play Store timers | Mandatory `INTERNET` for ads/analytics; background execution unreliable under Doze; wall-clock timing drifts; no reboot persistence; closed source. |
| Generic FOSS timers (WorkManager/AlarmManager) | Deferred by Doze, inexact on API 23+, no foreground-service ticker; no strict enforcement; no per-boot session restore. |
| Productivity/break apps | Bloated feature sets; require `INTERNET`; background timing fails under Doze; enforcement is notification-only. |
| Digital Wellbeing / Screen Time | Vendor-locked; no 20-20-20 preset; no strict overlay enforcement; no Quick Settings tile; no offline/reproducible build story. |
| Custom ROM / root solutions | Not accessible to 99% of users; not distributable via F-Droid. |