# Rollout Plan

## Release Phases

| Phase | Name | Trigger | Audience | Duration | Criteria to Enter Next Phase |
|-------|------|---------|----------|----------|------------------------------|
| 1 | Automated Build & Verify | Tag push (v*) or workflow_dispatch | Internal (CI) | ~15 min | All CI checks pass: build, lint, apksigner verify, SHA-256 match, SBOM generated, cosign sign, provenance attestation |
| 2 | GitHub Release Publish | Phase 1 success | All users (direct APK) | Immediate | Release created with APK, SHA-256, BOM, sigstore bundle, intoto attestation uploaded |
| 3 | F-Droid Ingestion | F-Droid metadata repo MR merged | F-Droid users | 2–7 days | Metadata repo accepts MR; app builds on F-Droid CI; appears in F-Droid client |
| 4 | Downstream Mirrors | F-Droid publication | IzzyOnDroid, Obtainium users | 1–3 days | Mirrors sync automatically; no action required |

## Gate Criteria

### Phase 1 → Phase 2 (CI Gate)
- `./gradlew assembleDebug assembleRelease lintDebug` exits 0
- `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk` shows expected certificate
- Computed SHA-256 matches hardcoded fingerprint in workflow
- `./gradlew cyclonedxBom` produces valid CycloneDX SBOM
- `cosign sign-blob` produces valid sigstore bundle
- `actions/attest-build-provenance` produces valid in-toto attestation

### Phase 2 → Phase 3 (F-Droid Gate)
- `scripts/update_fdroid_metadata.py` runs successfully, pins to current commit SHA
- MR opened to F-Droid metadata repo (fdroiddata) with updated commit hash
- F-Droid CI builds pass (lint, build, verify)
- App meets F-Droid inclusion criteria: 3 months active development (eligible 2027-02-17), no proprietary blobs, reproducible build

### Phase 3 → Phase 4 (Mirror Gate)
- F-Droid client shows new version
- IzzyOnDroid index updates (automatic, ~daily)
- Obtainium picks up GitHub Releases RSS feed (automatic, ~hourly)

## Rollback Procedure

| Scenario | Action | Command / Step | Data Impact |
|----------|--------|----------------|-------------|
| Broken release on GitHub | Delete tag | `git push --delete origin vX.Y.Z` | Users on old version unaffected; GitHub Release artifacts removed |
| Broken release on GitHub | Revert version.properties | `git revert <commit> && git push origin main` | Next build picks up reverted version |
| Broken F-Droid build | Close MR / revert MR | Close MR in fdroiddata repo | No user impact; old F-Droid version remains |
| Critical security issue | Emergency tag + hotfix | Push new patch tag (vX.Y.Z+1) with fix | Old APKs remain on GitHub Releases for manual downgrade |

**No database migrations** — DataStore is backward compatible. Old APKs remain on GitHub Releases indefinitely for manual installation.

## Monitoring During Rollout

| Signal | Source | Alert Threshold | Response |
|--------|--------|-----------------|----------|
| CI failure rate | GitHub Actions | Any failure on main | Block tag push; investigate |
| Crash rate | Play Console / F-Droid stats (opt-in) | >1% increase vs baseline | Hotfix release |
| Install failure reports | GitHub Issues, F-Droid forum | >3 reports same error | Investigate; rollback if systemic |
| SHA-256 mismatch | apksigner verify step | Any mismatch | Fail CI; do not publish |
| Signature verification failure | cosign verify / attestation verify | Any failure | Fail CI; do not publish |
| F-Droid build status | fdroiddata CI | Build fails | Fix metadata or build config; reopen MR |

**No staged/canary rollout** — direct APK distribution via GitHub Releases and F-Droid. Rollback is tag deletion + version.properties revert.