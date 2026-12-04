# Competitive Positioning

## Competitors

### Direct Competitors

| Competitor | Platform | Monetization | Key Limitations |
|------------|----------|--------------|-----------------|
| **Eye Care 20 20 20** | Android (Play Store) | Ads, `INTERNET` permission | No strict mode, no overlay enforcement, network access required |
| **ProtectYourVision** | Android (Play Store) | `INTERNET` permission | Basic timer only, no enforcement, network access required |
| **Stretchly** | Desktop (Linux/macOS/Windows) | Open source (GPL) | No Android version, no mobile integration |
| **Awareness** | macOS | Proprietary | Platform-locked, no Android, paid |
| **Digital Wellbeing** | Android (vendor) | Pre-installed | No 20-20-20 preset, no strict enforcement, vendor-locked |
| **Screen Time** | iOS / Android (vendor) | Pre-installed | No strict enforcement, no 20-20-20 workflow, platform-specific |

## Feature Matrix

| Feature | Vision 20-20-20 | Eye Care 20 20 20 | ProtectYourVision | Stretchly | Awareness | Digital Wellbeing | Screen Time |
|---------|-----------------|-------------------|-------------------|-----------|-----------|-------------------|-------------|
| **Platform** | Android (universal APK) | Android | Android | Desktop only | macOS only | Android (vendor) | iOS/Android (vendor) |
| **20-20-20 Preset** | ✅ Native | ✅ Native | ✅ Native | ✅ Configurable | ❌ Generic | ❌ Not preset | ❌ Not preset |
| **Strict Mode (enforced break)** | ✅ Hold-to-skip overlay | ❌ | ❌ | ✅ Optional | ❌ | ❌ | ❌ |
| **Zero `INTERNET` Permission** | ✅ | ❌ | ❌ | ✅ (desktop) | ❌ | ❌ (telemetry) | ❌ (telemetry) |
| **Natural Break Detection** | ✅ Screen-off ≥ threshold | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ |
| **Per-Boot Session Persistence** | ✅ Clock-restart validation | ❌ | ❌ | ✅ Session-based | ❌ | Partial | Partial |
| **Quick Settings Tile** | ✅ | ❌ | ❌ | N/A | ❌ | ✅ (vendor) | ✅ (vendor) |
| **Glance Widget** | ✅ | ❌ | ❌ | N/A | ❌ | Limited | Limited |
| **Reproducible Builds** | ✅ | ❌ | ❌ | ✅ | ❌ | ❌ | ❌ |
| **F-Droid Targeting** | ✅ | ❌ | ❌ | ✅ (via Flathub) | ❌ | ❌ | ❌ |
| **License** | GPL-3.0-or-later | Proprietary | Proprietary | GPL-3.0 | Proprietary | Proprietary | Proprietary |
| **Offline-First** | ✅ | ❌ | ❌ | ✅ | ❌ | ❌ | ❌ |
| **System-Level Integration** | ✅ Tile + Widget + Overlay | ❌ | ❌ | ❌ | ❌ | Partial | Partial |

## Differentiators

### 1. Privacy-First Architecture (Zero `INTERNET` Permission)
**Unique in Android 20-20-20 category.** No network stack, no telemetry, no analytics, no crash reporting endpoints. Runs entirely offline. F-Droid eligible by default.

### 2. Enforceable Strict Mode with Hold-to-Skip Overlay
System-level overlay (`TYPE_APPLICATION_OVERLAY`) blocks interaction until hold-to-skip gesture completes. No competitor offers enforceable breaks on Android; vendor tools only notify.

### 3. Natural Break Detection
Detects screen-off events ≥ configurable threshold (default 20s) as valid breaks. Respects real user behavior without false positives. No competitor implements this.

### 4. Per-Boot Session Persistence with Clock-Restart Validation
Survives reboots. Validates `SystemClock.elapsedRealtime()` vs wall clock on boot to detect time manipulation or missed intervals. Unique persistence model.

### 5. System-Level Integrations (Tile + Widget + Overlay)
- **Quick Settings Tile**: One-tap start/pause/reset, persistent across reboots
- **Glance Widget**: Live countdown, next-break preview, tap-to-launch
- **Hold-to-Skip Overlay**: Full-screen enforcement, accessible, dismissible only by intent

### 6. Reproducible Builds & F-Droid Targeting
Builds verified byte-for-byte identical. F-Droid CI/CD pipeline compatible. No proprietary blobs, no Play Services dependency.

### 7. GPL-3.0-or-later License
Copyleft ensures downstream freedom. Competitors are proprietary or permissive (Stretchly).

### 8. Universal APK (Single Binary)
Supports all ABIs (arm64-v8a, armeabi-v7a, x86, x86_64), all Android 8.0+ API levels. No split APKs, no dynamic delivery.

## Positioning Statement

> **The only privacy-first, enforceable, offline 20-20-20 timer for Android with system-level integrations.**

### Positioning Axes

| Axis | Vision 20-20-20 | Competitors |
|------|-----------------|-------------|
| **Privacy** | Zero network, zero telemetry | All require `INTERNET` or phone home |
| **Enforcement** | Hold-to-skip overlay (system) | Notification-only, dismissible |
| **Intelligence** | Natural break detection | Fixed intervals only |
| **Persistence** | Per-boot + clock validation | Session-only or none |
| **Integration** | Tile + Widget + Overlay | At most one entry point |
| **Distribution** | F-Droid, reproducible, GPL | Play Store only, proprietary |
| **Platform** | Universal Android APK | Vendor-locked or desktop-only |

## Win/Loss Criteria

### Win Conditions (Must Achieve)

| Criterion | Metric | Target |
|-----------|--------|--------|
| **F-Droid Acceptance** | Merge into fdroiddata | ✅ Merged |
| **Reproducible Build Verification** | `apksigner` + `diffoscope` | Byte-for-byte match |
| **Strict Mode Reliability** | Overlay survives rotation, split-screen, PiP | 100% in instrumentation tests |
| **Natural Break Detection Accuracy** | False positive rate (screen-off ≥ 20s counted as break) | < 2% |
| **Per-Boot Persistence** | Session restores correctly after cold boot, time change, timezone change | 100% in integration tests |
| **Quick Settings Tile Availability** | Tile appears and functions on Android 7.0+ | 100% device coverage |
| **Glance Widget Functionality** | Widget updates ≤ 1min latency, tap opens app | 99% reliability |
| **Zero `INTERNET` Permission** | `aapt dump permissions` shows no INTERNET | Verified per release |
| **GPL-3.0 Compliance** | All deps compatible, license headers present | Automated check in CI |

### Loss Conditions (Dealbreakers)

| Condition | Consequence | Mitigation |
|-----------|-------------|------------|
| `INTERNET` permission sneaks in (transitive dep) | F-Droid rejection, privacy claim broken | `allowBackup=false`, dependency audit in CI |
| Strict mode overlay crashes on Android 14+ | Enforcement fails, core differentiator lost | Target SDK 34, test on emulator matrix |
| Natural break detection drains battery | Uninstall rate spikes | `JobScheduler` + `PowerManager` wake-lock discipline |
| Per-boot persistence loses data on OTA update | User trust broken | `DeviceAdminReceiver` not used; rely on `elapsedRealtime` validation |
| Reproducible build fails on new Gradle/AGP | F-Droid pipeline breaks | Pin toolchain versions, `build-cache` disabled |
| Glance widget fails on Pixel Launcher / OneUI / MIUI | System integration claim broken | Test on 5+ OEM launchers per release |

### Competitive Moat Sustainability

| Moat | Durability | Threat |
|------|------------|--------|
| Zero `INTERNET` + F-Droid | High (policy-enforced) | Google Play policy shift unlikely |
| Strict overlay enforcement | Medium (API stability) | Android 15+ may restrict `TYPE_APPLICATION_OVERLAY` |
| Natural break detection | High (algorithmic) | Patent unlikely, but easily copied if published |
| Reproducible builds | High (process) | Requires discipline, not tech |
| GPL-3.0 copyleft | High (legal) | Prevents proprietary forks |
| Universal APK | Medium (tooling) | AAB becoming mandatory for Play; irrelevant for F-Droid |

### Go-to-Market Implications

1. **F-Droid First**: Primary distribution. Play Store build optional, signed with separate key.
2. **Privacy Communities**: Target privacy-focused forums (PrivacyTools, r/privacy, GrapheneOS, CalyxOS).
3. **Accessibility Angle**: Strict mode + overlay = accessible enforcement (TalkBack compatible).
4. **Developer Transparency**: Reproducible builds + GPL = auditability selling point.
5. **No Growth Hacks**: No analytics, no referral, no cloud sync. Growth via trust only.