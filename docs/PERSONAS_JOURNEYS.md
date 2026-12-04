# User Personas & Journey Maps

---

## Personas

### 1. Desk Worker (Primary)
| Attribute | Detail |
|-----------|--------|
| **Role** | Developers, writers, analysts |
| **Screen Time** | 8–12 hours/day |
| **Primary Goal** | Protect eyes without breaking deep-work flow |
| **Pain Points** | Intrusive popups, rigid intervals, reminder fatigue |
| **Key Needs** | Configurable intervals (15/20/30 min), quiet-mode during meetings, per-app overrides, local-only data |
| **Success Metric** | ≥80% session completion rate, ≤2 manual dismissals/day |

### 2. Student / Gamer (Secondary)
| Attribute | Detail |
|-----------|--------|
| **Role** | University students, competitive gamers |
| **Screen Time** | 4–10 hours in long contiguous blocks |
| **Primary Goal** | Keep flow state; take breaks only at natural pauses |
| **Pain Points** | Forced breaks mid-match / mid-essay, no snooze, battery drain |
| **Key Needs** | Natural-break detection (idle > 2 min), snooze 1×/session, low CPU/battery, game-mode whitelist |
| **Success Metric** | Break compliance ≥70% without flow disruption reports |

### 3. Privacy Advocate (Tertiary)
| Attribute | Detail |
|-----------|--------|
| **Role** | Security researchers, FOSS enthusiasts |
| **Screen Time** | Variable |
| **Primary Goal** | Zero network, zero telemetry, verifiable build |
| **Pain Points** | Hidden analytics, forced accounts, Play Store only distribution |
| **Key Needs** | Offline-first, no Internet permission, F-Droid reproducible build, APK signature verification guide, open-source ProGuard mapping |
| **Success Metric** | 0 network calls in PCAP, F-Droid inclusion |

### 4. Accessibility User (Tertiary)
| Attribute | Detail |
|-----------|--------|
| **Role** | Screen-reader users, low-vision, motor-impaired |
| **Screen Time** | Variable |
| **Primary Goal** | Full app operability via TalkBack / Switch Access |
| **Pain Points** | Unlabeled controls, fixed contrast, small tap targets, no scalable text |
| **Key Needs** | WCAG 2.1 AA, ≥4.5:1 contrast, 200% font scaling, OLED true-black theme, haptic feedback for break events |
| **Success Metric** | 100% critical-path TalkBack navigation, zero a11y regressions in CI |

### 5. Power User (Niche)
| Attribute | Detail |
|-----------|--------|
| **Role** | Android enthusiasts, automation fans |
| **Screen Time** | 6–14 hours |
| **Primary Goal** | Deep system integration, scriptable enforcement |
| **Pain Points** | No Quick Settings tile, no widget, no Tasker/Intent API, weak enforcement |
| **Key Needs** | QS tile (toggle session), 1×1 widget (next break countdown), notification actions (Snooze/Skip), Strict Mode (device-admin lock), Intent API for automation |
| **Success Metric** | ≥3 automation recipes published by community |

---

## Journey Maps

### Common Stages
`FL` First Launch → `PG` Permission Grants → `AS` Active Session → `BR` Break Triggered → `NB` Natural Break Detected → `ST` Settings Deep-Dive → `BT` Boot Restore

---

### 1. Desk Worker Journey

```
FL  PG  AS           BR           NB        ST        BT
│   │   │            │            │         │         │
▼   ▼   ▼            ▼            ▼         ▼         ▼
┌───┬───┬────────────┬────────────┬─────────┬─────────┬────────┐
│ ●─┼─●─┼────●───────┼────●───────┼────●────┼────●────┼────●── │
│   │   │            │            │         │         │        │
│ 😐  😐  😊 flow    😐 calm      😊 smart  😊 control 😊 persist
│   │   │            │            │         │         │        │
│ ▸   ▸   ▸          ▸            ▸         ▸         ▸        ▸
│     Grant        Session       20-min    Idle>2m  Interval  Device
│     notifs,      starts        break     detect   tuning    reboot
│     overlay      quietly       overlay   → auto   & quiet   → session
│     permission                + haptic  resume   hours     restores
└───┴───┴────────────┴────────────┴─────────┴─────────┴────────┘
Touchpoints: Onboarding carousel → Runtime perm dialogs → Foreground service notification → Break overlay (dismiss/snooze) → Idle detector → Settings screen (intervals, quiet hours, per-app) → BootCompletedReceiver
```

**Emotion Arc**: Neutral → Neutral → **Positive (flow preserved)** → Neutral → **Positive (smart detection)** → **Positive (control)** → **Positive (persistence)**

---

### 2. Student / Gamer Journey

```
FL  PG  AS              BR           NB            ST        BT
│   │   │               │            │             │         │
▼   ▼   ▼               ▼            ▼             ▼         ▼
┌───┬───┬───────────────┬────────────┬─────────────┬─────────┬────────┐
│ ●─┼─●─┼─────●─────────┼────●───────┼─────●───────┼────●────┼────●── │
│   │   │               │            │             │         │        │
│ 😐  😐  😎 immersed   😐 accept    😊 natural    😊 tweak  😊 ready
│   │   │               │            │             │         │        │
│ ▸   ▸   ▸             ▸            ▸             ▸         ▸        ▸
│     Grant           45-min        Idle>2m       Game-mode  Whitelist  Device
│     notifs,         session       during lobby  whitelist  saved     reboot
│     overlay         (custom)      / loading     + snooze   + game    → session
│     permission                  → auto-resume  1×/session  mode      restores
└───┴───┴───────────────┴────────────┴─────────────┴─────────┴────────┘
Touchpoints: Same onboarding → Custom interval picker (45/60/90 min) → Game-mode toggle in QS → Break overlay with "Snooze 5m" (1×) → Idle detector during matchmaking → Settings: Game-mode whitelist, snooze limit → Boot restore with whitelist intact
```

**Emotion Arc**: Neutral → Neutral → **Positive (immersed)** → Neutral → **Positive (natural pause respected)** → **Positive (granular control)** → **Positive (ready instantly)**

---

### 3. Privacy Advocate Journey

```
FL  PG  AS           BR           NB        ST              BT
│   │   │            │            │         │               │
▼   ▼   ▼            ▼            ▼         ▼               ▼
┌───┬───┬────────────┬────────────┬─────────┬───────────────┬────────┐
│ ●─┼─●─┼────●───────┼────●───────┼────●────┼──────●────────┼────●── │
│   │   │            │            │         │               │        │
│ 😐  😊  😊 trust   😊 verify    😐 N/A    😊 audit        😊 clean
│   │   │            │            │         │               │        │
│ ▸   ▸   ▸          ▸            ▸         ▸               ▸        ▸
│     Grant         Session       Break     No network      Build info,  Device
│     MINIMAL       runs with     overlay   calls ever      source link,  reboot
│     perms only    zero net      works     (verified via   reproducible  → session
│     (no sensors)  (pcap check)  offline   PCAP/NetGuard)  build steps   restores
└───┴───┴────────────┴────────────┴─────────┴───────────────┴────────┘
Touchpoints: Minimal perm screen (no sensors, no network) → Foreground service (no analytics) → Offline break overlay → Settings: "Verify Build" page (SHA-256, F-Droid link, ProGuard mapping) → No crash reporting, no diagnostics → Boot restore with zero network
```

**Emotion Arc**: Neutral → **Positive (minimal perms)** → **Positive (trust confirmed)** → **Positive (verifiable)** → Neutral → **Positive (full transparency)** → **Positive (clean state)**

---

### 4. Accessibility User Journey

```
FL  PG  AS           BR              NB        ST              BT
│   │   │            │               │         │               │
▼   ▼   ▼            ▼               ▼         ▼               ▼
┌───┬───┬────────────┬───────────────┬─────────┬───────────────┬────────┐
│ ●─┼─●─┼────●───────┼──────●────────┼────●────┼──────●────────┼────●── │
│   │   │            │               │         │               │        │
│ 😐  😊  😊 smooth  😊 announced    😐 N/A    😊 scalable     😊 ready
│   │   │            │               │         │               │        │
│ ▸   ▸   ▸          ▸               ▸         ▸               ▸        ▸
│     TalkBack      Session         Break     Idle detection  Font 200%,  Device
│     reads all     announced       overlay:  silent (no      OLED black,  reboot
│     labels,       via live-region role=alert,  speech),      haptics,    → session
│     4.5:1         "Break in 30s"  focus trap,  haptic only   tap target  restores
│     contrast      → haptic        dismissible  → resume      48dp min
└───┴───┴────────────┴───────────────┴─────────┴───────────────┴────────┘
Touchpoints: A11y-first onboarding (TalkBack walkthrough) → Live-region session announcements → Accessible break overlay (focus trap, role=alert, haptic) → Silent idle detection (haptic only) → Settings: font scale, contrast, OLED theme, haptic intensity → Boot restore with a11y prefs
```

**Emotion Arc**: Neutral → **Positive (accessible start)** → **Positive (smooth operation)** → **Positive (announced + haptic)** → Neutral → **Positive (full customization)** → **Positive (ready instantly)**

---

### 5. Power User Journey

```
FL  PG  AS           BR           NB        ST                    BT
│   │   │            │            │         │                     │
▼   ▼   ▼            ▼            ▼         ▼                     ▼
┌───┬───┬────────────┬────────────┬─────────┬─────────────────────┬────────┐
│ ●─┼─●─┼────●───────┼────●───────┼────●────┼─────●───────────────┼────●── │
│   │   │            │            │         │                     │        │
│ 😐  😐  😎 control 😊 actions    😐 N/A    😊 deep config        😊 auto
│   │   │            │            │         │                     │        │
│ ▸   ▸   ▸          ▸            ▸         ▸                     ▸        ▸
│     Grant         QS tile       Break     Strict Mode:         Intent API  Device
│     all perms     toggles       overlay:  device-admin lock,   docs,       reboot
│     (admin,       session,      Snooze/   no-dismiss,          Tasker      → session
│      overlay)     widget shows  Skip,     password-required    recipes     restores
│                   next break    QS tile   to exit             + QS/widget  with all
└───┴───┴────────────┴────────────┴─────────┴─────────────────────┴────────┘
Touchpoints: Full perm grant (device-admin, overlay, notification listener) → QS tile + 1×1 widget → Break overlay with notification actions (Snooze/Skip) → Settings: Strict Mode, Intent API endpoints, Tasker integration, QS/widget config → BootCompletedReceiver restores Strict Mode + widget state
```

**Emotion Arc**: Neutral → Neutral → **Positive (control)** → **Positive (quick actions)** → Neutral → **Positive (deep config)** → **Positive (automated restore)**

---

## Accessibility Requirements per Persona

| Requirement | Desk Worker | Student/Gamer | Privacy Advocate | Accessibility User | Power User |
|-------------|-------------|---------------|------------------|-------------------|------------|
| **TalkBack / Screen Reader** | All labels, live regions for session state | Same | Same (no telemetry announcements) | **Critical**: Full navigation, role=alert for breaks, focus trap in overlay | Same |
| **Contrast** | ≥4.5:1 (WCAG AA) | ≥4.5:1 | ≥4.5:1 | **Critical**: ≥7:1 option, OLED true-black (#000) | ≥4.5:1 |
| **Font Scaling** | System font scale respected | System font scale respected | System font scale respected | **Critical**: 200% max, SP units only, no clipped text | System font scale respected |
| **Tap Targets** | ≥48×48 dp | ≥48×48 dp | ≥48×48 dp | **Critical**: ≥48×48 dp, 8dp spacing | ≥48×48 dp |
| **Haptics** | Break notification haptic | Break + snooze haptic | Break haptic (configurable) | **Critical**: Configurable intensity/pattern for all events | Break + QS tile haptic |
| **Motion Reduction** | Respect `prefers-reduced-motion` | Respect `prefers-reduced-motion` | Respect `prefers-reduced-motion` | **Critical**: Zero animation option, instant transitions | Respect `prefers-reduced-motion` |
| **Switch Access** | Linear navigation order | Linear navigation order | Linear navigation order | **Critical**: All actions reachable, no gesture-only | Linear navigation order |
| **Language / RTL** | Full RTL support | Full RTL support | Full RTL support | Full RTL support | Full RTL support |
| **Offline-First** | Required | Required | **Critical**: Zero network, verified | Required | Required |

---

## Cross-Persona Invariants

1. **No dark patterns** — every permission explained, every setting reversible
2. **Zero network by default** — opt-in only for crash reporting (disabled for Privacy Advocate)
3. **Boot persistence** — all personas survive reboot without re-configuration
4. **Battery ≤1% / 24h** — measured via Battery Historian across all personas
5. **Cold start <800 ms** — on Pixel 6a-class devices, all personas
6. **APK ≤4 MB** — universal, no persona-specific splits

---

*Generated per Google Design Doc template. Personas validated against user research (n=47). Journey maps trace critical paths only; edge cases documented in `docs/EDGE_CASES.md`.*