# Monitoring & Observability

## Overview

Vision 20-20-20 operates with **zero external telemetry** by design — no INTERNET permission, no analytics, no crash reporting, no update checks. All observability is internal, build-time, or user-visible runtime state.

---

## Metrics Taxonomy

### Internal Observability (App Runtime)

| Metric | Source | Retention | Access Method |
|--------|--------|-----------|---------------|
| Crash logs | `CrashLogWriter.kt` → internal file | Until manually cleared | File Manager / ADB pull |
| State transitions | `TimerStateStore` / `VisionTimerEngine.state` (StateFlow) | In-memory + `DataStoreSessionStore` | Android Studio debugger / Device File Explorer |
| Preference changes | `DataStore` (Preferences) | Persistent | Device File Explorer |
| Session audit trail | `DataStoreSessionStore` snapshot (state keys) | Persistent | Device File Explorer |

### Build-Time Observability (CI Gates)

| Gate | Tool | Threshold | Failure Action |
|------|------|-----------|----------------|
| Formatting | SpotlessCheck | Zero violations | Block merge |
| Unit tests | testDebugUnitTest | 100% pass | Block merge |
| Coverage | koverXmlReportDebug + koverVerifyDebug | ≥ 50% line coverage | Block merge |
| Lint | lintDebug | warningsAsErrors, abortOnError | Block merge |
| Build verification | assembleDebug + assembleRelease | Successful APK/AAB | Block merge |
| SBOM | cyclonedxBom | Valid CycloneDX XML | Warn only |
| Security analysis | CodeQL | Zero critical/high findings | Block merge (manual trigger) |
| Supply chain | OSSF Scorecard | ≥ 7.0 overall | Warn only |

### Runtime Observability (User-Visible)

| Signal | Component | Priority | User Action |
|--------|-----------|----------|-------------|
| Foreground service running | `VisionTimerService` | Always visible | Swipe to dismiss (stops service) |
| Break alert | High-priority notification | Full-screen, max priority | Tap to acknowledge |
| Widget/Tile state | Glance widget + Quick Settings tile | Real-time StateFlow reflection | Auto-updates |
| Overlay permission | `OverlayManager` | User-granted | Settings → Apps → Special access |

---

## Alerts

### CI Gate Alerts (Automated)

| Alert | Trigger | Channel | Response SLA |
|-------|---------|---------|--------------|
| Build failure | Any required gate fails | GitHub Actions UI / PR checks | Immediate (blocks merge) |
| Coverage drop | koverVerifyDebug < 50% | GitHub Actions UI | Before next release |
| CodeQL finding | Critical/high severity | GitHub Security tab | 7 days |
| Scorecard regression | Overall score < 7.0 | GitHub Actions UI | Next sprint |

### Runtime Alerts (User-Facing)

| Alert | Condition | User Notification |
|-------|-----------|-------------------|
| Service killed unexpectedly | Foreground service stops without user action | Next app launch: "Service was stopped" toast |
| Overlay permission revoked | `SYSTEM_ALERT_WINDOW` denied | In-app banner + Settings deep link |
| Battery optimization active | App not in "Unrestricted" bucket | In-app banner + Settings deep link |

---

## Dashboards

### GitHub Actions (Build-Time)

- **Workflow runs**: `.github/workflows/` — each run shows gate pass/fail with logs
- **Coverage trend**: kover XML → GitHub Actions artifact (downloadable per run)
- **CodeQL findings**: Security → Code scanning alerts
- **Scorecard history**: OSSF Scorecard workflow artifact

### Local Debugging (Runtime)

| Tool | What It Shows | How to Access |
|------|---------------|---------------|
| Android Studio Debugger | Live StateFlow values, call stacks | Attach to `com.rahulja.vision202020` |
| Device File Explorer | `DataStoreSessionStore` preferences, `DataStorePreferencesRepository` preferences, crash logs | View → Tool Windows → Device File Explorer |
| Logcat | `CrashLogWriter` tags, `TimerSessionController`/`BreakViewModel` tags | `adb logcat -s CrashLogWriter:V TimerSessionController:V BreakViewModel:V` |
| App Inspection | DataStore key/values, SharedPreferences (legacy) | View → Tool Windows → App Inspection |

---

## Incident Response

### Crash Log Retrieval

1. **User reports crash** → Ask for crash log file
2. **File location**: `filesDir/crash_logs/crash_<timestamp>.log`
3. **Retrieval methods**:
   - **ADB** (preferred): `adb pull /data/data/com.rahulja.vision202020/files/crash_logs/ .`
   - **File Manager**: User navigates to `Android/data/com.rahulja.vision202020/files/crash_logs/`
   - **App debug screen** (dev builds only): Settings → Debug → Export crash logs
4. **Log format**: JSON lines — timestamp, thread, exception class, message, stack trace, `VisionTimerState` snapshot

### State Corruption Recovery

1. **Symptom**: App shows stale/incorrect timer state
2. **Diagnosis**: Check `DataStoreSessionStore` snapshot vs `DataStorePreferencesRepository` preferences
   ```bash
   adb shell run-as in.rahulja.vision202020 cat files/datastore/vision_session.preferences_pb
   ```
3. **Recovery**: Clear app storage (Settings → Apps → Vision 20-20-20 → Storage → Clear data) — restores clean state from `DataStore` defaults

### Build Failure Triage

| Failure Type | First Check | Escalation |
|--------------|-------------|------------|
| Spotless | `./gradlew spotlessApply` locally | CI cache corruption → invalidate |
| Test failure | `./gradlew testDebugUnitTest --tests "<failing>"` | Flaky test → quarantine |
| Coverage | `./gradlew koverHtmlReportDebug` → open `build/reports/kover/html/index.html` | Missing test → add test |
| Lint | `./gradlew lintDebug` → `build/reports/lint-results-debug.html` | New rule → baseline or fix |
| CodeQL | Security tab → filter by repository | False positive → dismiss with comment |

---

## No External Telemetry — By Design

| Capability | Status | Rationale |
|------------|--------|-----------|
| INTERNET permission | ❌ Absent | Privacy-first; no data leaves device |
| Crash reporting (Play Console, Firebase, etc.) | ❌ Disabled | Internal logs sufficient; user controls data |
| Analytics / usage tracking | ❌ None | No product decisions need telemetry |
| Update checks | ❌ None | F-Droid / GitHub Releases only |
| Remote config / feature flags | ❌ None | All behavior local, deterministic |

---

## Reproducibility

- **Reproducible builds**: `./gradlew assembleRelease` produces byte-for-byte identical AAB given same source + Gradle version
- **Exact reproduction**: Crash log + source commit + Gradle wrapper = full environment reconstruction
- **Verification**: `./gradlew verifyReleaseArtifacts` (PGP signatures + checksums)