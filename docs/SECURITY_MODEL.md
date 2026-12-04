# Security & Privacy Threat Model

## Assets

| Asset | Description | Sensitivity |
|-------|-------------|-------------|
| User Preferences | 20-20-20 interval, break duration, theme, sound, vibration, auto-start | Low |
| Session Snapshot | In-progress timer state (remaining time, cycle count) for crash recovery | Low |
| Foreground Service State | Health-service notification, timer running flag | Low |
| Overlay Windows | Break alert full-screen activity, overlay permission grant state | Medium (screen access) |
| Notification Channels | Break alerts, timer progress, channel IDs | Low |
| Boot Receiver State | Auto-restart flags after reboot/update | Low |
| Signing Key (Release) | SHA-256 fingerprint published in README; cosign attestation on releases | High (supply chain) |
| Build Artifacts | Reproducible APK, deterministic build outputs | Medium (integrity) |

No PII, credentials, health records, location, contacts, or network identifiers are stored or processed.

---

## Threats

| ID | Threat | STRIDE | Likelihood | Impact |
|----|--------|--------|------------|--------|
| T1 | Malicious app reads overlay content | Spoofing, Information Disclosure | Low | Medium |
| T2 | Malicious app injects touches into break overlay | Tampering, Elevation of Privilege | Low | Medium |
| T3 | Notification listener steals break alerts | Information Disclosure | Low | Low |
| T4 | Battery exemption abuse keeps app awake | Denial of Service | Low | Low |
| T5 | Boot receiver triggered by unrelated package | Tampering | Low | Low |
| T6 | Compromised signing key publishes malicious update | Tampering, Repudiation | Very Low | Critical |
| T7 | Non-reproducible build hides injected code | Tampering | Low | High |
| T8 | Dependency supply-chain attack (transitive) | Tampering | Low | High |
| T9 | Foreground service killed by system, timer lost | Denial of Service | Medium | Low |
| T10 | Overlay permission revoked mid-break | Denial of Service | Medium | Low |
| T11 | Full-screen intent blocked by OEM policy | Denial of Service | Medium | Low |
| T12 | Notification permission denied, breaks silent | Denial of Service | Medium | Low |

---

## Mitigations

| Threat | Mitigation | Residual |
|--------|------------|----------|
| T1 | No sensitive data in overlay; only timer text. `FLAG_SECURE` on break activity prevents screenshots/recording. | Low |
| T2 | Overlay is `TYPE_APPLICATION_OVERLAY` (not `TYPE_SYSTEM_ALERT`); touch passthrough disabled; break dismissal requires explicit button. | Low |
| T3 | Notification content is generic ("Break time"); no user data. Channel `importance=HIGH` only for visibility. | Low |
| T4 | Battery exemption requested via `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; user must explicitly grant. No background work without it. | Low |
| T5 | Receiver checks `MY_PACKAGE_REPLACED` and `BOOT_COMPLETED` only; no exported intent-filters for third-party calls. | Low |
| T6 | Signing key SHA-256 published in README. Releases signed with cosign + GitHub Attestation (SLSA Level 3). F-Droid verifies source↔binary match. | Very Low |
| T7 | Gradle `isMinifyEnabled=false` (R8 off), deterministic `buildConfig`, fixed `sourceDateEpoch`. Reproducible builds verified via `apksigner verify --print-certs` and diff. | Low |
| T8 | All deps GPL-3.0-or-later compatible. `dependencyVerification` metadata in `gradle/verification-metadata.xml`. No proprietary blobs. Renovate updates pinned to verified hashes. | Low |
| T9 | Session snapshot persisted to DataStore every tick; foreground service `START_STICKY` restores timer on restart. | Low |
| T10 | Overlay permission checked before each break; if revoked, fallback to full-screen intent + notification. User guided to Settings. | Low |
| T11 | Full-screen intent requires `USE_FULL_SCREEN_INTENT` granted; if denied, notification + overlay fallback chain. | Low |
| T12 | Notification permission requested at first run; if denied, overlay + full-screen intent used. No silent failure. | Low |

---

## Residual Risk

| Risk | Acceptance Rationale |
|------|---------------------|
| OEM kills foreground service despite `START_STICKY` | Timer state persists; user sees break on next unlock. Acceptable for wellness app. |
| Overlay permission revoked without user awareness | Android shows persistent notification when overlay active; revocation requires explicit Settings action. |
| Full-screen intent blocked by vendor (e.g., MIUI, ColorOS) | Fallback chain (overlay → notification) covers 99%+ devices. Documented in FAQ. |
| Signing key compromise | Cosign + GitHub Attestation + F-Droid verification provide multi-party detection. Key rotation procedure documented. |
| Dependency supply-chain via transitive dep | Verification metadata + license scan + pinned hashes reduce window. Acceptable for GPL-only graph. |
| Deterministic build drift across Gradle/AGP versions | `sourceDateEpoch` pinned; CI builds on fixed Docker image. Reproducibility tested per release. |

---

## Privacy Summary

- **Zero network access**: `android.permission.INTERNET` not declared. No telemetry, analytics, crash reporting, or update checks.
- **Zero accounts**: No authentication, no identity, no cloud sync.
- **Local-only storage**: `DataStore` preferences + session snapshot. Encrypted at rest by Android file-based encryption.
- **Permissions user-granted & revocable**: Overlay, full-screen intent, notifications, battery exemption — all require explicit user action in Settings.
- **No exported attack surface**: Only `QuickSettingsTile`, `AppWidgetProvider`, and `BroadcastReceiver(BOOT_COMPLETED, MY_PACKAGE_REPLACED)` exported. All `android:enabled="true"` `android:exported="false"` except those three.
- **GPL-3.0-or-later**: Source available; user can audit, rebuild, redistribute.