## Problem Statement

### User Pain

Knowledge workers, developers, and students spend 8–12+ hours daily on screens. The 20-20-20 rule (every 20 minutes, look 20 feet away for 20 seconds) is commonly recommended to reduce digital eye strain, dry eye, and accommodation spasm, though evidence for the exact timing is limited. Yet adherence is near zero because:

- **No trustworthy timer exists**: Play Store timer apps require `INTERNET` permission, serve ads, embed analytics SDKs, or upload usage telemetry. Users who value privacy cannot install them.
- **Android kills background timers**: Doze mode, App Standby, battery optimization, and background execution limits (API 26+) stop `CountDownTimer`, `Handler`, `AlarmManager.setExact()`, and `WorkManager` periodic work. Timers drift, fire late, or never fire.
- **Wall-clock dependence breaks timing**: Most apps use `System.currentTimeMillis()`. NTP sync, manual time changes, timezone shifts, and daylight-saving transitions stretch or shrink work intervals silently.
- **Reboots lose session state**: OS updates, OTA reboots, and power cycles reset in-memory timers. Users must manually restart; compliance breaks.
- **Weak enforcement is ignored**: Soft notifications are dismissed. Without a hard blocker (overlay or full-screen intent), users skip breaks.
- **No offline update path**: F-Droid/IzzyOnDroid/Obtainium users need reproducible, verifiable builds without proprietary Google Play Services dependencies.

### Why Existing Solutions Fail

| Category | Failure Mode |
|----------|--------------|
| **Play Store timers** | `INTERNET` permission mandatory for ads/analytics; background execution unreliable; wall-clock timing; no reboot persistence; closed source. |
| **Generic FOSS timers** | Use `WorkManager`/`AlarmManager` — deferred by Doze, inexact on API 23+, no foreground-service ticker; no strict enforcement; no per-boot session restore. |
| **Productivity/break apps** | Bloated feature sets (pomodoro, analytics, cloud sync); require `INTERNET`; background timing fails under Doze; enforcement is notification-only. |
| **Digital Wellbeing / Screen Time** | Vendor-locked; no 20-20-20 preset; no strict overlay enforcement; no Quick Settings tile; no offline/reproducible build story. |
| **Custom ROM / root solutions** | Not accessible to 99% of users; not distributable via F-Droid. |

### Scale & Platform Constraints

- **Android 8–15 (API 26–35)**: Background execution limits tighten each release. Foreground service with `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` (or `HEALTH` on API 34+) is the only reliable execution context.
- **Doze / App Standby**: Device idle maintenance windows are the *only* times non-foreground alarms fire. A 20-minute interval cannot rely on them.
- **Battery optimization whitelists**: User-opt-in only; cannot be assumed. System must work without whitelist.
- **`SYSTEM_ALERT_WINDOW`**: Granted via Settings intent; revocable. Overlay must degrade gracefully to full-screen notification when denied.
- **Per-boot persistence**: `BOOT_COMPLETED` + `ACTION_MY_PACKAGE_REPLACED` are the only reliable restore entry points. `elapsedRealtime()` resets to zero on boot; wall-clock does not.
- **Reproducible builds**: F-Droid requires deterministic APKs from source. No timestamps, no `INTERNET` in manifest, pinned dependencies, hermetic Gradle.
- **Universal APK**: Single artifact for arm64-v8a, armeabi-v7a, x86, x86_64. No dynamic feature modules, no Play Asset Delivery.

### What the System Must Achieve

1. **Zero-network guarantee**: `android.permission.INTERNET` absent from manifest. No analytics, no crash reporting, no update checks.
2. **Deadline-driven monotonic timing**: Every interval computes an absolute `elapsedRealtime()` deadline at start. Ticker wakes every second via foreground service `Handler`; missed ticks are detected by comparing `now` to deadline — intervals never stretch.
3. **Foreground service lifecycle**: Service starts on user action, boot, or package replace. Holds `WAKE_LOCK` only for the ticker callback; releases between ticks. Notification shows live countdown (low priority) and break alert (high priority, full-screen intent).
4. **Strict enforcement mode**: When enabled, break skip requires hold-to-confirm on a `SYSTEM_ALERT_WINDOW` overlay (or full-screen `BreakActivity` fallback). Notification actions *cannot* skip.
5. **Per-boot session persistence**: `SessionStore` snapshots `TimerStatus` + `bootCount` + `screenOffAtMs` to a dedicated DataStore. On restore, clock-restart detection validates snapshot freshness: deadlines > 1 hour in future or `screenOffAtMs > now` are discarded.
6. **Quick Settings tile + Glance widget**: Tile toggles start/pause/stop; widget shows live countdown. Both read `StateFlow` from `VisionTimerStateHolder` — no IPC latency.
7. **Reproducible, universal APK**: Gradle configured for deterministic builds (`buildConfigField` timestamps disabled, `reproducibleFileOrder`, pinned `gradle/libs.versions.toml`). Signed with `v1`/`v2`/`v3`/`v4` schemes. F-Droid metadata scripted and pinned to commit hash.
8. **GPL-3.0-or-later compliance**: All dependencies license-compatible. No proprietary blobs. Source builds on F-Droid CI.

### Non-Goals

- Cloud sync, multi-device, accounts, telemetry, analytics, ads, in-app purchases.
- Pomodoro, custom interval chains, or non-20-20-20 presets (extension point exists, not in v1).
- Wear OS, Android Auto, TV (extension points documented).
- Accessibility-service-based gaze detection (future enforcement mode).