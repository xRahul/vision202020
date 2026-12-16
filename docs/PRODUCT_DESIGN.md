# Vision 20-20-20 — Product Design Document

## 1. Product Vision

**Vision 20-20-20** is a privacy-first, offline-capable Android app that helps users follow the **20-20-20 rule** for eye strain prevention: *every 20 minutes of screen work, look at something 20 feet away for at least 20 seconds.*

**Core principles:**
- **No network, no accounts, no tracking** — works entirely offline
- **Respects system resources** — foreground service only when active, minimal battery
- **Enforceable breaks** — optional strict mode prevents skipping
- **Universal APK** — single binary for all architectures, reproducible builds
- **Open source (GPL-3.0-or-later)** — verifiable, auditable, distributable via F-Droid

---

## 2. Target Users

| Persona | Needs | How Vision Serves |
|---------|-------|-------------------|
| **Desk workers** (devs, writers, analysts) | Unobtrusive reminders, configurable intervals | Default 20/20, adjustable 10–30 min work, 15–60 sec rest |
| **Students / gamers** | Long sessions, don't want to lose flow | Snooze (1–10 min), natural break detection (screen off ≥ 5 min) |
| **Privacy advocates** | No data collection, no network | Zero permissions for network, local-only DataStore |
| **Accessibility users** | Screen reader support, high contrast | OLED black theme, TalkBack labels, scalable text |
| **Power users** | Quick actions without opening app | QS tile, Glance widget, notification actions |

---

## 3. User Flows

### 3.1 First Launch

1. App opens to **Main Screen** (idle state)
2. Permission cards shown for:
   - **Display over other apps** (break overlay)
   - **Notifications** (timer ticker + break alert)
   - **Full-screen intent** (break screen on lock screen)
   - **Battery optimization exemption** (reliable background timer)
3. User grants/denies each; cards disappear when granted
4. User taps **Start** → 20-min countdown begins

### 3.2 Active Work Session

```
Main Screen → [Working: 19:45] → [Pause] → [Resume]
                     ↓ tick/sec
              [Working: 00:00] → Break starts
```

- Circular progress + time remaining + elapsed
- **Pause** (manual): freezes deadline, shows "Paused" badge
- **Reset**: restarts current 20-min cycle, session continues
- **Stop**: ends session, returns to Idle
- **Take Break Now**: immediate break (skip to rest)

### 3.3 Break Phase

Two enforcement modes (user choice in Settings):

| Mode | Behavior |
|------|----------|
| **Blocker Overlay** (default) | Full-screen overlay appears on break start. **Strict off**: Skip button (tap). **Strict on**: Hold-to-skip (≥1.5s) + confirmation dialog. Snooze always available. |
| **Notification Only** | High-priority break notification with full-screen intent. Tap → `BreakActivity` (lock screen). Same strict-mode rules. |

**Break screen elements:**
- Circular countdown (20 sec default; long breaks show `MM:SS`)
- Fixed 20-20-20 guidance plus one rotating short suggestion when Break Suggestions is on; long breaks show an idea title and body (or a generic fallback when suggestions are off)
- **Skip** (or hold-to-skip) → completes break, starts next work cycle
- **Snooze** (5 min default) → dismisses break, schedules new break after snooze
- **Strict mode badge** when enabled

**Long breaks (default OFF):** when enabled, every `longBreakIntervalCycles` cycles (2–6, default 3) is a long break lasting `longBreakDurationMinutes` minutes (1–15, default 5). Snoozing keeps the pending break type; disabling long breaks converts a snoozed long break to short, while an active long break finishes as long. Start, reset, stop, and natural breaks reset the cycle counter.

### 3.4 Natural Break Detection

- If screen turns **off** (user locks phone, walks away) for ≥ `naturalBreakMinutes` (default 5):
  - Work accumulator **resets**
  - Fresh 20-min cycle starts on **screen on**
- **Manual pause is never auto-cleared** — only user can resume
- Works during snooze too: long screen-off → fresh work cycle

### 3.5 Quick Actions (No App Open)

| Surface | Action |
|---------|--------|
| **QS Tile** | Tap: toggle start/pause. Long press: open app. |
| **Glance Widget** | Tap: toggle (or open break screen if strict+break). Shows status + time. |
| **Notification** | Working: Pause/Resume, Take Break, Reset, Stop. Break: Skip (non-strict), Snooze, Stop. Snoozed: Take Break, Stop. Idle: Start. |

### 3.6 Settings

All settings persist immediately (DataStore), apply to running session via `engine.updatePreferences()`:

| Setting | Range | Default | Effect |
|---------|-------|---------|--------|
| Work duration | 10–30 min | 20 | Cycle length |
| Rest duration | 15–60 sec | 20 | Short break length |
| Long breaks | On/Off | Off | Enable periodic longer breaks |
| Long break interval | 2–6 cycles | 3 | Short breaks before a long break |
| Long break duration | 1–15 min | 5 | Long break length |
| Break suggestions | On/Off | On | Show rotating tip/idea during breaks |
| Natural break threshold | 2–15 min | 5 | Screen-off time to count as break |
| Snooze duration | 1–10 min | 5 | Delay before next break |
| Enforcement mode | Blocker Overlay / Notification Only | Blocker Overlay | How break UI appears |
| Strict mode | On/Off | Off | Hold-to-skip + confirmation |
| Sound | On/Off | On | Break alert sound |
| Vibration | On/Off | On | Break alert vibration |
| Theme | Light / Dark / OLED Black | OLED Black | App + overlay + widget theme |
| Start on boot | On/Off | Off | Auto-start session after reboot |

---

## 4. UI/UX Design

### 4.1 Visual Language

- **Color scheme**: Material 3 dynamic colors + three fixed themes (Light, Dark, OLED Black)
- **OLED Black** (`#000000` background): True black for AMOLED battery savings, default
- **Typography**: System fonts, `ExtraBold` for timer, `SemiBold` for buttons
- **Spacing**: 4 dp base unit, 16 dp card padding
- **Corner radius**: 16 dp cards, 14 dp buttons, 12 dp chips

### 4.2 Main Screen States

| State | Visual | Actions |
|-------|--------|---------|
| **Idle** | Gray circle, "Ready to start", large **Start** button | Start |
| **Working** | Primary color circle, countdown, progress ring | Pause, Take Break, Reset, Stop |
| **Working (paused)** | Amber circle, "Paused", time frozen | Resume, Take Break, Reset, Stop |
| **Break** | Red circle, break countdown (long break shows "Long Break" and `MM:SS`) | Skip (or hold), Snooze |
| **Snoozed** | Blue circle, snooze countdown | Take Break, Stop |

### 4.3 Break Screen (Overlay / Activity)

- **Full-screen**, `FLAG_KEEP_SCREEN_ON`
- **System cutout**: `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`
- **Strict mode**: Skip button → hold → confirmation dialog (inline, no Dialog window)
- **Theme**: Matches app theme (OLED Black default)

### 4.4 Settings Screen

- **Cards** grouped by category: Timer, Break, Enforcement, Alerts, Appearance, Startup
- **ToggleRow** for booleans, **FilterChip** group for theme, **OutlinedButton** for battery exemption
- Version shown at bottom (from `PackageManager`)

### 4.5 Accessibility

- **TalkBack**: All controls labeled (`contentDescription`), live regions for timer
- **Scalable text**: `autoSize = TextAutoSize.StepBased` on timer
- **High contrast**: OLED Black theme, Material 3 color roles
- **Screen reader**: Break confirmation announced via `paneTitle` semantics

---

## 5. Platform Integrations

### 5.1 Quick Settings Tile

- **Icon**: `ic_stat_vision` (monochrome)
- **Label**: "Vision 20-20-20"
- **States**: `ACTIVE` (running), `INACTIVE` (idle)
- **Tap**: `BreakActionPolicy.tapAction()` in strict breaks (opens break screen), otherwise `TimerCommands.toggle()` — smart toggle (start if idle, pause if working, resume if paused)
- **Long press**: Open `MainActivity`

### 5.2 Glance Widget

| Size | Layout |
|------|--------|
| **Small** (110×70) | Status text + action button |
| **Large** (180×110) | Title + status text + action button |

- **Colors**: `VisionGlanceColorProviders` (theme-aware)
- **Button label**: `TimerPresentation.actionLabel(context, status, strictMode)` — contextual (Start/Pause/Resume/Open/Skip/Rest Now)
- **Strict mode + break**: Tap opens `BreakActivity` (not toggle)

### 5.3 Notifications

| Channel | Importance | Use |
|---------|------------|-----|
| `channel_vision_timer` | LOW | Ongoing timer ticker (no sound/vibration per tick) |
| `channel_vision_break_v2` | HIGH | Break alert (full-screen intent, sound/vibration per prefs) |

**Timer notification actions** (contextual):
- Working: Pause / Resume, Take Break, Reset, Stop
- Break: Skip (non-strict), Snooze, Stop (non-strict)
- Snoozed: Take Break, Stop
- Idle: Start

**Break alert notification**: Posted once per break, `setWhen(future)` + chronometer countdown, `setFullScreenIntent(BreakActivity)`.

### 5.4 Boot & Background

- `BootReceiver`: `BOOT_COMPLETED` + `MY_PACKAGE_REPLACED`
- Reads `Settings.Global.BOOT_COUNT` (`data/session/BootCount.kt`); no app-owned counter in `SharedPreferences`
- Clears the saved session on the write lane; if `startOnBoot` enabled → `VisionTimerService.start()` (`ACTION_START`, fresh session)
- Session restore validates boot count + clock restart via `DataStoreSessionStore`/`SessionRestorer`

---

## 6. Configuration & Limits

| Parameter | Min | Max | Default | Stored In |
|-----------|-----|-----|---------|-----------|
| Work duration | 10 min | 30 min | 20 min | DataStore |
| Rest duration | 15 sec | 60 sec | 20 sec | DataStore |
| Long breaks enabled | — | — | Off | DataStore |
| Long break interval | 2 cycles | 6 cycles | 3 cycles | DataStore |
| Long break duration | 1 min | 15 min | 5 min | DataStore |
| Break suggestions | — | — | On | DataStore |
| Natural break | 2 min | 15 min | 5 min | DataStore |
| Snooze | 1 min | 10 min | 5 min | DataStore |
| Strict mode | — | — | Off | DataStore |
| Enforcement | — | — | Blocker Overlay | DataStore |
| Sound | — | — | On | DataStore |
| Vibration | OFF / LOW / MEDIUM / HIGH | — | MEDIUM | DataStore |
| Theme | — | — | OLED Black | DataStore |
| Start on boot | — | — | Off | DataStore |

**Clamping**: `DataStorePreferencesRepository` (the `PreferencesRepository` port) clamps at **read** (flow map) and **write** (edit). UI inputs also bounded.

---

## 7. Release & Distribution

### 7.1 Versioning

- **versionCode**: Monotonic integer (git commit count + 1, or overridden)
- **versionName**: Semantic (MAJOR.MINOR.PATCH)
- **Source of truth**: `version.properties` (committed to repo)
- **Release workflow**: Tags `v*` trigger build; `workflow_dispatch` with `patch|minor|major` bump

### 7.2 Release Artifacts

| Artifact | Purpose |
|----------|---------|
| `in.rahulja.vision202020-v{version}-release.apk` | Universal APK (all ABIs) |
| `{apk}.sha256` | Checksum for verification |
| `{apk}.sigstore.json` | cosign blob signature |
| `{apk}.intoto.jsonl` | GitHub attestation (SLSA provenance) |
| `in.rahulja.vision202020-v{version}-bom.json` | CycloneDX SBOM |

### 7.3 Distribution Channels

| Channel | Method | Verification |
|---------|--------|--------------|
| **GitHub Releases** | `release.yml` uploads artifacts to tag | SHA-256, cosign, attestation |
| **F-Droid** | `metadata/in.rahulja.vision202020.yml` pinned to commit | Reproducible build from source |
| **IzzyOnDroid** | Mirrors F-Droid repo | Same as F-Droid |
| **Obtainium** | GitHub Releases RSS | User verifies SHA-256 |

**F-Droid requirements**: 3 months active development (first commit 2026-11-17 → eligible 2027-02-17).

### 7.4 Signing Key

- **SHA-256**: `9ec14141874c3a8f2e3843f52582c311880fe5417eb6f097fdf8515db92f2511`
- Published in README for user verification
- Stored **only** in GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`)
- CI **fails** if secrets missing (no debug/self-signed fallback)

---

## 8. Metrics & Success Criteria (Internal)

Since the app has **no analytics**, success is measured by:

| Metric | Target |
|--------|--------|
| **Crash-free rate** | 99.9%+ (Play Console / GitHub issues) |
| **Foreground service ANR rate** | < 0.1% |
| **Overlay permission grant rate** | > 80% (required for blocker mode) |
| **Notification permission grant rate** | > 90% |
| **Battery exemption grant rate** | > 70% |
| **F-Droid inclusion** | Achieved by 2027-02-17 |
| **Release cadence** | Monthly patch, quarterly minor |

---

## 9. Roadmap (High-Level)

| Phase | Features | Status |
|-------|----------|--------|
| **1.0** (Current) | Core timer, overlay, tile, widget, notifications, strict mode, themes, boot restore | ✅ Released |
| **1.1** | Accessibility service for gaze detection (optional), per-app enforcement | 📋 Planned |
| **1.2** | Wear OS tile, complication | 📋 Planned |
| **2.0** | Multi-profile (work/study/gaming), export session logs (CSV), cloud sync (opt-in, separate flavor) | 💭 Future |

---

## 10. Competitive Positioning

| App | Network | Strict Mode | Overlay | Tile/Widget | F-Droid | License |
|-----|---------|-------------|---------|-------------|---------|---------|
| **Vision 20-20-20** | ❌ | ✅ | ✅ | ✅ | 🎯 | GPL-3.0 |
| Eye Care 20 20 20 | ✅ (ads) | ❌ | ❌ | ❌ | ❌ | Proprietary |
| ProtectYourVision | ✅ | ❌ | ❌ | ❌ | ❌ | Proprietary |
| Stretchly (Desktop) | ❌ | ✅ | N/A | N/A | ✅ | BSD |
| Awareness (macOS) | ❌ | ❌ | N/A | N/A | ❌ | MIT |

**Differentiators**: Fully offline, enforceable breaks, system-level integrations (tile, widget, overlay), reproducible builds, open source.

---

## 11. Localization Status

| Language | Code | Status |
|----------|------|--------|
| English (US) | `en-US` | ✅ Complete (all strings) |
| *Others* | — | 📋 Planned (see `TRANSLATING.md`) |

String resources in `app/src/main/res/values/strings.xml` + `values-*/`.

---

## 12. Support & Feedback Channels

- **Issues**: GitHub Issues (bug reports, feature requests)
- **Discussions**: GitHub Discussions (questions, tips)
- **Security**: `SECURITY.md` (private vulnerability reporting)
- **Contributing**: `CONTRIBUTING.md` (PR process, code style)

---

## 13. Appendix: Key User Stories

| ID | Story | Acceptance |
|----|-------|------------|
| US-01 | As a user, I want to start a 20-min work timer with one tap | Timer starts, notification shows countdown |
| US-02 | As a user, I want a break reminder that I cannot ignore | Strict mode + overlay → hold-to-skip required |
| US-03 | As a user, I want the timer to survive phone restart | BootReceiver restores session from DataStore |
| US-04 | As a user, I want to control the timer without opening the app | QS tile, widget, notification actions all work |
| US-05 | As a privacy-conscious user, I want zero network traffic | No INTERNET permission, no analytics, no crash reporting |
| US-06 | As a user with OLED screen, I want true black theme | OLED Black theme uses `#000000` background |
| US-07 | As a user, I want to verify the APK I install matches source | SHA-256 in README, cosign + attestation on releases |
| US-08 | As a user, I want breaks to count when I naturally look away | Screen off ≥ 5 min → work accumulator resets |