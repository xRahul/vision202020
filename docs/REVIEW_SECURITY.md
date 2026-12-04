# Vision 20-20-20 Security & Privacy Review

**Against:** OWASP Mobile Top 10 2024 + Google Play Security Requirements
**Date:** 2026-12-04
**Scope:** Full codebase audit (app/, gradle/, .github/workflows/)

---

## Executive Summary

| Area | Verdict | OWASP | Priority |
|------|---------|-------|----------|
| Network Attack Surface | PASS | M1 | — |
| Local Data Protection | CONCERN | M5 | P1 |
| IPC Security | CONCERN | M3 | P1 |
| Permission Minimization | PASS | M5 | — |
| Overlay Security | CONCERN | M9 | P2 |
| Crash Log Exposure | CONCERN | M9 | P2 |
| Supply Chain | PASS | M6 | — |
| Signing & Provenance | PASS | M10 | — |
| Runtime Hardening | CONCERN | M8 | P1 |
| Intent Validation | PASS | M3 | — |

**Overall Posture:** Strong privacy-first architecture. Zero network code. Good supply chain hygiene. Key gaps: DataStore encryption at rest, exported receiver validation, R8 minifyEnabled=true but ProGuard rules incomplete for reflection, crash logs world-readable on older API.

---

## 1. Network Attack Surface

**Verdict:** PASS  
**OWASP:** M1 (Improper Credential Usage) — N/A, no credentials used  
**Gap:** None. App declares `INTERNET` only via transitive Glance dependency and explicitly removes it with `tools:node="remove"`. No network code in app module. No third-party analytics, crash reporters, or telemetry SDKs.  
**Fix:** None needed.  
**Priority:** —  

**Evidence:**
- `AndroidManifest.xml:12-13` — `ACCESS_NETWORK_STATE` removed
- No `OkHttp`, `Retrofit`, `Firebase`, `Play Services` dependencies
- `libs.versions.toml` — no networking libraries

---

## 2. Local Data Protection

**Verdict:** CONCERN  
**OWASP:** M5 (Insecure Data Storage)  
**Gap:** DataStore preferences stored as unencrypted `preferences_pb` protobuf files in app-private directory. On rooted devices or via `adb backup` (pre-Android 12), data is readable. `SessionSnapshot` contains absolute timestamps (`deadlineTimestampMs`, `breakStartedTimestampMs`, `screenOffAtMs`) and boot count — low sensitivity but reconstructs user behavior patterns.  
**Fix:** 
1. Switch to `datastore-preferences-encrypted` (requires `androidx.security:security-crypto`) for `vision_preferences` and `vision_session` stores.
2. Add `android:hasFragileUserData="false"` to manifest (already implied by `allowBackup="true"` but make explicit).
3. Exclude `vision_preferences.preferences_pb` from backup (currently only `vision_session` and crash logs excluded).

**Priority:** P1

**Evidence:**
- `PreferencesRepository.kt:10` — `preferencesDataStore(name = "vision_preferences")` unencrypted
- `SessionStore.kt:16` — `preferencesDataStore(name = "vision_session")` unencrypted
- `data_extraction_rules.xml:5-6` — session + crash logs excluded, preferences NOT excluded
- `SessionSnapshot.kt:11-13` — bootCount, screenOffAtMs, timestamps persisted

---

## 3. IPC Security

**Verdict:** CONCERN  
**OWASP:** M3 (Insecure Communication) — IPC channel validation  
**Gap:** `BootReceiver` exported=true with no action validation beyond string match. `VisionWidgetReceiver` (Glance) exported=true — relies on Glance framework validation. `VisionTileService` properly protected by `BIND_QUICK_SETTINGS_TILE` permission. `VisionTimerService` correctly `exported=false`.  
**Fix:**
1. In `BootReceiver.onReceive`: validate `intent.action` against allowlist **before** `goAsync()` (currently line 30 does this but after `goAsync()` — move up).
2. Add `android:permission="android.permission.RECEIVE_BOOT_COMPLETED"` to BootReceiver (system holds this, prevents spoofed broadcasts).
3. WidgetReceiver: Glance handles internally; no action needed.

**Priority:** P1

**Evidence:**
- `AndroidManifest.xml:86-93` — BootReceiver exported, no permission
- `BootReceiver.kt:28-30` — action check after `goAsync()`
- `VisionTileService` protected by `BIND_QUICK_SETTINGS_TILE` (Manifest:69)

---

## 4. Permission Minimization

**Verdict:** PASS  
**OWASP:** M5 (Insecure Data Storage) — over-permissioning  
**Gap:** None. Each dangerous permission justified:
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` — timer runs in background
- `SYSTEM_ALERT_WINDOW` — break overlay (core feature)
- `POST_NOTIFICATIONS` — timer/break notifications (API 33+)
- `USE_FULL_SCREEN_INTENT` — break alert on lock screen (API 26+)
- `RECEIVE_BOOT_COMPLETED` — auto-start timer on boot

All are user-visible, documented, and required for core functionality. No `CAMERA`, `LOCATION`, `MICROPHONE`, `CONTACTS`, `STORAGE`.

**Fix:** None needed.  
**Priority:** —  

---

## 5. Overlay Security

**Verdict:** CONCERN  
**OWASP:** M9 (Reverse Engineering & Tampering) — tapjacking / overlay abuse  
**Gap:** `OverlayManager` uses `TYPE_APPLICATION_OVERLAY` (correct, not `TYPE_SYSTEM_ALERT`). Flags: `FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN | FLAG_KEEP_SCREEN_ON`. **Missing**: `FLAG_SECURE` on overlay window to prevent screenshot/recording of break screen (low risk), and no explicit tapjacking protection beyond `FLAG_NOT_TOUCH_MODAL`. On Android 12+ `TYPE_APPLICATION_OVERLAY` is restricted but still vulnerable to touch forwarding attacks.  
**Fix:**
1. Add `layoutParams.flags |= WindowManager.LayoutParams.FLAG_SECURE` to prevent screen capture of break overlay.
2. Consider `FLAG_NOT_FOCUSABLE` for non-interactive portions (but break screen needs touch).
3. Validate `Settings.canDrawOverlays()` before each show (already done).

**Priority:** P2

**Evidence:**
- `OverlayManager.kt:56-68` — layoutParams flags
- `OverlayManager.kt:46` — `TYPE_APPLICATION_OVERLAY` (API 26+)
- `OverlayManager.kt:52` — `canDrawOverlays()` gate

---

## 6. Crash Log Exposure

**Verdict:** CONCERN  
**OWASP:** M9 (Reverse Engineering & Tampering) — information leakage  
**Gap:** `CrashLogWriter` writes to `context.filesDir/crash-logs/last-crash.txt` (app-private, mode 0600 by default). **However**: on Android ≤9 (API ≤28), `Context.MODE_WORLD_READABLE` was possible but not used here. `filesDir` is app-private. Risk: stack traces may contain PII if user code throws with sensitive data in messages (unlikely for this app). Crash logs excluded from backup (good).  
**Fix:**
1. Sanitize stack traces: strip package names from non-app frames, redact any `Intent` extras in trace.
2. Add max file size / rotation (currently single file overwritten).
3. Consider encrypting crash log with AES-GCM using Android Keystore key (overkill for this threat model).

**Priority:** P2

**Evidence:**
- `CrashLogWriter.kt:21` — `context.filesDir` (private)
- `CrashLogWriter.kt:44-47` — atomic write via temp+rename
- `data_extraction_rules.xml:6` — excluded from backup

---

## 7. Supply Chain

**Verdict:** PASS  
**OWASP:** M6 (Insufficient Cryptography) — supply chain integrity  
**Gap:** None. Dependencies pinned in `libs.versions.toml` with exact versions. CycloneDX BOM generated via `cyclonedx-bom` plugin (v3.6.1) on every CI build and release. CodeQL scanning on push/PR/schedule. Dependency review workflow. Renovate configured for updates.  
**Fix:** 
1. Add `dependency-check` (OWASP) or `gradle-dependency-scan` for CVE scanning beyond CodeQL.
2. Pin Gradle wrapper checksum in `gradle/wrapper/gradle-wrapper.properties` (already done via `gradle/actions/setup-gradle`).

**Priority:** —  

**Evidence:**
- `libs.versions.toml` — all versions pinned
- `build.gradle.kts:7` — `cyclonedx.bom` plugin
- `.github/workflows/ci.yml:46` — `cyclonedxBom` on every build
- `.github/workflows/codeql.yml` — CodeQL java-kotlin analysis
- `.github/workflows/dependency-review.yml` — PR dependency review

---

## 8. Signing & Provenance

**Verdict:** PASS  
**OWASP:** M10 (Extraneous Functionality) — build integrity  
**Gap:** None. Release signing keys from GitHub Secrets (base64-encoded keystore). `apksigner verify --print-certs` validates SHA-256 digest matches F-Droid `AllowedAPKSigningKeys`. Cosign signs SHA-256 checksums. SLSA provenance via `actions/attest-build-provenance` (v3). Reproducible build: `vcsInfo.include = false`.  
**Fix:** None needed.  
**Priority:** —  

**Evidence:**
- `release.yml:87-97` — keystore from secret, decoded to `/tmp/keystore` (umask 077)
- `release.yml:111-119` — `apksigner verify` + SHA-256 match against F-Droid key
- `release.yml:131-148` — cosign + attest-build-provenance
- `build.gradle.kts:102` — `vcsInfo.include = false`

---

## 9. Runtime Hardening

**Verdict:** CONCERN  
**OWASP:** M8 (Security Misconfiguration) — hardening flags  
**Gap:** `isMinifyEnabled = true` + `isShrinkResources = true` in release (good). ProGuard rules cover Glance, Room, WorkManager reflection (good). **Missing:**
1. `android:debuggable="false"` explicit in release (default but make explicit).
2. ProGuard: `-keepattributes SourceFile,LineNumberTable` kept (good for crash logs) but consider stripping in release for anti-reversing.
3. No `networkSecurityConfig` (not needed, no network).
4. No `android:extractNativeLibs="false"` (no native libs).

**Fix:**
1. Add `debuggable false` to release buildType (explicit).
2. Add `-stripattributes SourceFile,LineNumberTable` to ProGuard for release-only (keep in debug).
3. Consider `-dontobfuscate` off (currently on via `proguard-android-optimize.txt`).

**Priority:** P1

**Evidence:**
- `build.gradle.kts:98-106` — minifyEnabled, shrinkResources, proguardFiles
- `proguard-rules.pro:37` — `-keepattributes *Annotation*, InnerClasses, Signature, SourceFile, LineNumberTable`
- `build.gradle.kts:141-143` — `dependenciesInfo.includeInApk = false`

---

## 10. Intent Validation

**Verdict:** PASS  
**OWASP:** M3 (Insecure Communication) — intent hijacking  
**Gap:** None. All `PendingIntent` uses `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT` (API 23+). Service actions use `PendingIntent.getForegroundService` (correct for foreground service promotion). Break launcher uses `PendingIntent.getActivity` with `FLAG_IMMUTABLE`. Tile service uses `startActivityAndCollapse` with `PendingIntent` on API 34+. No `PendingIntent.getBroadcast` or `getService` (deprecated).  
**Fix:** None needed.  
**Priority:** —  

**Evidence:**
- `NotificationHelper.kt:237-242` — `getForegroundService` + `FLAG_IMMUTABLE`
- `BreakLauncher.kt:15-19` — `getActivity` + `FLAG_IMMUTABLE`
- `VisionTileService.kt:90-94` — `getActivity` + `FLAG_IMMUTABLE` + `startActivityAndCollapse`

---

## Remediation Priority Order

| Priority | Area | Effort |
|----------|------|--------|
| P1 | Local Data Protection (encrypted DataStore) | Medium |
| P1 | IPC Security (BootReceiver permission + validation order) | Low |
| P1 | Runtime Hardening (explicit debuggable=false, strip line numbers) | Low |
| P2 | Overlay Security (FLAG_SECURE) | Low |
| P2 | Crash Log Exposure (sanitize + rotation) | Medium |

---

## Compliance Checklist

| Requirement | Status | Notes |
|-------------|--------|-------|
| OWASP M1: Network security | ✅ | No network |
| OWASP M2: Crypto | ✅ | No crypto used |
| OWASP M3: IPC/Intent | ⚠️ | BootReceiver hardening needed |
| OWASP M4: Auth | ✅ | No auth |
| OWASP M5: Storage | ⚠️ | Encrypted DataStore needed |
| OWASP M6: Supply chain | ✅ | SBOM, CodeQL, pinned deps |
| OWASP M7: Code quality | ✅ | Lint, tests, Kover 50% |
| OWASP M8: Hardening | ⚠️ | debuggable, strip symbols |
| OWASP M9: Anti-tamper | ⚠️ | Overlay FLAG_SECURE, crash logs |
| OWASP M10: Extraneous | ✅ | Minimal permissions, no dead code |
| Google Play: Target SDK 36 | ✅ | compileSdk=36, targetSdk=36 |
| Google Play: 64-bit | ✅ | No native code |
| Google Play: Permissions justified | ✅ | All documented |
| Google Play: Data safety form | ✅ | No collection, local only |
| F-Droid: Reproducible | ✅ | vcsInfo=false, pinned versions |

---

## Appendix: Files to Modify

| File | Changes |
|------|---------|
| `app/build.gradle.kts` | Add `androidx.security:security-crypto`, `datastore-preferences-encrypted`; explicit `debuggable false` |
| `app/proguard-rules.pro` | Add `-stripattributes SourceFile,LineNumberTable` (release only) |
| `app/src/main/AndroidManifest.xml` | Add `android:permission="android.permission.RECEIVE_BOOT_COMPLETED"` to BootReceiver |
| `app/src/main/java/.../BootReceiver.kt` | Move action validation before `goAsync()` |
| `app/src/main/java/.../OverlayManager.kt` | Add `FLAG_SECURE` to layoutParams |
| `app/src/main/java/.../CrashLogWriter.kt` | Add sanitization + rotation |
| `app/src/main/res/xml/data_extraction_rules.xml` | Add exclude for `vision_preferences.preferences_pb` |

---

*Generated by automated security review. Manual verification recommended before release.*