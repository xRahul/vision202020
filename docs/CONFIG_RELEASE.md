# Configuration Matrix & Release Criteria

## Configuration Matrix

All user-facing settings with ranges, defaults, validation rules, and persistence behavior.

| Setting | Type | Range / Values | Default | Validation | Persistence |
|---------|------|----------------|---------|------------|-------------|
| Work duration | Integer (minutes) | 10–30 | 20 | `10 <= value <= 30` | DataStore (Int) |
| Short rest duration | Integer (seconds) | 15–60 | 20 | `15 <= value <= 60` | DataStore (Int) |
| Long breaks enabled | Boolean | `true`, `false` | `false` | None | DataStore (Boolean) |
| Long break interval | Integer (cycles) | 2–6 | 3 | `2 <= value <= 6` | DataStore (Int) |
| Long break duration | Integer (minutes) | 1–15 | 5 | `1 <= value <= 15` | DataStore (Int) |
| Break suggestions enabled | Boolean | `true`, `false` | `true` | None | DataStore (Boolean) |
| Natural break threshold | Integer (minutes) | 2–15 | 5 | `2 <= value <= 15` | DataStore (Int) |
| Snooze duration | Integer (minutes) | 1–10 | 5 | `1 <= value <= 10` | DataStore (Int) |
| Enforcement mode | Enum | `BLOCKER_OVERLAY`, `NOTIFICATION_ONLY` | `BLOCKER_OVERLAY` | Must be valid enum | DataStore (String) |
| Strict mode | Boolean | `true`, `false` | `false` | None | DataStore (Boolean) |
| Sound enabled | Boolean | `true`, `false` | `true` | None | DataStore (Boolean) |
| Vibration intensity | Enum | `OFF`, `LOW`, `MEDIUM`, `HIGH` | `MEDIUM` | Must be valid enum | DataStore (String) |
| Theme | Enum | `LIGHT`, `DARK`, `OLED_BLACK` | `OLED_BLACK` | Must be valid enum | DataStore (String) |
| Start on boot | Boolean | `true`, `false` | `false` | None | DataStore (Boolean) |

**Validation notes:**
- All integer settings validated at input time (UI + DataStore serializer)
- Enum settings validated via sealed class / type-safe preference keys
- Invalid persisted values fall back to defaults on read
- Cross-field validation: long break interval/duration and short rest are independent; long-break options are only shown when Long Breaks is enabled

---

## Release Criteria

Definition of Done for every release candidate. All gates must pass.

| Gate | Command / Check | Pass Criteria |
|------|-----------------|---------------|
| Unit tests | `./gradlew koverVerifyDebug` | Coverage >= 50% (lines), all tests pass |
| Instrumented tests | `./gradlew connectedDebugAndroidTest` | All tests pass on API 24+ device/emulator |
| Lint | `./gradlew lintDebug` | Zero warnings (`warningsAsErrors=true`, `abortOnError=true`) |
| Code style | `./gradlew spotlessCheck` | Zero formatting violations |
| Debug build | `./gradlew assembleDebug` | APK produced, installs, launches |
| Release build | `./gradlew assembleRelease` | APK produced, installs, launches |
| Release signing | `apksigner verify --print-certs app/release/app-release.apk` | SHA-256 matches production keystore |
| Universal APK | `bundletool build-apks --mode=universal` | Single universal APK (no ABI/density splits) |
| Version bump | `cat version.properties` | `versionCode` and `versionName` incremented |
| F-Droid metadata | `fdroid update -c` (if version changed) | `metadata/in.rahulja.vision202020.yml` updated |
| Changelog | `./gradlew generateChangelog` | `CHANGELOG.md` generated from conventional commits |
| SBOM | `./gradlew cyclonedxBom` | `build/reports/sbom.cyclonedx.json` valid CycloneDX |
| Cosign signature | `cosign sign-blob --yes release.apk` | Signature + GitHub attestation on all artifacts |

**Gate order:** Unit → Instrumented → Lint → Spotless → Debug Build → Release Build → Signing → Universal APK → Version → F-Droid → Changelog → SBOM → Cosign

---

## Rollback Criteria

Automatic rollback triggers for a released version.

| Trigger | Detection | Action |
|---------|-----------|--------|
| Crash rate > 1% (24h) | Play Console / Firebase Crashlytics | Halt rollout, ship hotfix with incremented versionCode |
| ANR rate > 0.5% (24h) | Play Console vitals | Halt rollout, investigate, hotfix |
| Critical bug reported | User report + reproduction | Hotfix within 24h if data-loss/security; 72h otherwise |
| Lint regression in hotfix | CI fails on hotfix branch | Do not release; fix lint first |
| Signing mismatch | `apksigner verify` fails on release artifact | Rebuild with correct keystore, re-sign, re-verify |
| VersionCode collision | Play Console rejects upload | Increment versionCode, rebuild, re-sign |

**Rollback procedure:**
1. Tag bad release `rollback/v<versionName>-<timestamp>`
2. Revert version.properties to previous versionCode/versionName
3. Build, sign, verify hotfix
4. Ship hotfix as new versionCode (never reuse)
5. Post-mortem within 48h