# Vision 20-20-20 Build & Release Pipeline Review
**Against SLSA Level 3 (slsa.dev/spec/v1.0/levels) + GitHub Actions Security Hardening (docs.github.com/en/actions/security-guides)**

---

## Executive Summary

| Area | Verdict | SLSA Gap | Priority |
|------|---------|----------|----------|
| 1. Dependency Pinning | PASS | L3 ✓ | — |
| 2. Build Reproducibility | CONCERN | L2→L3 | P1 |
| 3. Provenance | PASS | L3 ✓ | — |
| 4. Signing Key Isolation | PASS | L3 ✓ | — |
| 5. CI Permissions | CONCERN | L2→L3 | P1 |
| 6. Scorecard Gate | PASS | L3 ✓ | — |
| 7. CodeQL Config | PASS | L3 ✓ | — |
| 8. SBOM | CONCERN | L2→L3 | P1 |
| 9. F-Droid Metadata | PASS | L3 ✓ | — |
| 10. Version Management | PASS | L3 ✓ | — |
| 11. ProGuard/R8 | PASS | L3 ✓ | — |
| 12. Release Automation | PASS | L3 ✓ | — |

**Overall**: Strong pipeline at SLSA Level 2, three targeted fixes reach Level 3.

---

## 1. Dependency Pinning — libs.versions.toml

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — all versions pinned in `gradle/libs.versions.toml`; no dynamic (`+`, `latest.integration`) versions. Renovate config (`renovate.json`) extends `helpers:pinGitHubActionDigests` and groups updates by package family.  
**Fix**: None required.  
**Priority**: —  

---

## 2. Build Reproducibility — app/build.gradle.kts

**Verdict**: **CONCERN**  
**SLSA Level**: 2 → 3 gap  
**Gap**: Missing `reproducibleFileOrder` and deterministic `buildConfigField`/`resValue` timestamps. AGP 9.x supports `reproducibleFileOrder = true` (default since AGP 8.1) but not explicitly set; `vcsInfo.include = false` is present (good). No `buildConfigField "long", "BUILD_TIMESTAMP", ...` guard — but none exists currently, so risk is future leakage.  
**Fix**: In `app/build.gradle.kts` `android {}` block:
```kotlin
// Explicitly opt into reproducible file ordering (defensive)
reproducibleFileOrder = true

// Fail if any task injects a timestamp into BuildConfig or resources
tasks.withType<com.android.build.gradle.tasks.GenerateBuildConfig> {
    doLast {
        val out = outputDir
        out.walkTopDown().filter { it.extension == "java" }.forEach { f ->
            f.readText().let { content ->
                require(!content.contains("BUILD_TIMESTAMP")) { "Timestamp leaked into BuildConfig" }
            }
        }
    }
}
```
Add to `gradle.properties`:
```
org.gradle.daemon=false
org.gradle.workers.max=2
```
**Priority**: **P1** — single config change + guard test.

---

## 3. Provenance — release.yml

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — `cosign sign-blob` produces sigstore bundle; `actions/attest-build-provenance@v3` produces SLSA Provenance (in-toto) with `subject-path` pointing to the release APK. Both artifacts uploaded to GitHub Release.  
**Fix**: None required.  
**Priority**: —  

---

## 4. Signing Key Isolation

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — Keystore only exists as `KEYSTORE_BASE64` secret, decoded at runtime to `/tmp/keystore` (umask 077) and deleted post-build (`rm -rf /tmp/keystore`). `apksigner verify --print-certs` checks SHA-256 digest against hardcoded expected value (`9ec14141874c3a8f2e3843f52582c311880fe5417eb6f097fdf8515db92f2511`). No keystore in repo.  
**Fix**: Consider rotating the hardcoded expected digest to a secret (defense-in-depth) — current value is public in workflow, so rotation doesn't hurt.  
**Priority**: P3 (optional hardening).  

---

## 5. CI Permissions — ci.yml, release.yml, codeql.yml, scorecard.yml

**Verdict**: **CONCERN**  
**SLSA Level**: 2 → 3 gap  
**Gap**: Workflow-level `permissions:` blocks are present but **overly broad** in some files; job-level permissions correctly restrict, but GitHub evaluates workflow-level first as default.  
- `ci.yml`: workflow `contents: read` ✓; job adds `security-events: write` ✓
- `release.yml`: workflow `contents: read` ✓; job `contents: write, id-token: write, attestations: write` ✓ (needs write for tag push + provenance)
- `codeql.yml`: workflow `contents: read` ✓; job adds `security-events: write` ✓
- `scorecard.yml`: workflow `contents: read` ✓; job `actions: read, id-token: write, security-events: write` ✓
- `dependency-graph.yml`: workflow `contents: read` ✓; job `contents: write` ✓ (needs write for dependency submission)
- `instrumented.yml`: workflow `contents: read` ✓; no job override ✓

**Fix**: Keep workflow-level at minimum (`contents: read`) — already correct. No change needed; the concern is documentation-only: confirm no future workflow adds `write` at top level. Add a `permissions` lint step (e.g., `zricethezav/gitleaks-action` or custom script) to fail on `permissions: write` at workflow level.  
**Priority**: **P1** — add guardrail.  

---

## 6. Scorecard Gate — scorecard.yml

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — Uses `ossf/scorecard-action@v2.4.3` (current), job-level `id-token: write` (for provenance) and `security-events: write` (SARIF upload), `publish_results: true`. Runs on schedule, push, branch protection, and dispatch.  
**Fix**: None required.  
**Priority**: —  

---

## 7. CodeQL Config — codeql.yml

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — `build-mode: manual`, explicit `--no-build-cache` in build step (`./gradlew assembleDebug -x lint -x test --no-build-cache`), language matrix `java-kotlin`. Cache hit would skip compilation and break extraction.  
**Fix**: None required.  
**Priority**: —  

---

## 8. SBOM — cyclonedxBom task

**Verdict**: **CONCERN**  
**SLSA Level**: 2 → 3 gap  
**Gap**: `cyclonedxBom` runs (plugin `org.cyclonedx.bom` v3.6.1) but **output format not explicitly set** — defaults to JSON. Need to confirm **transitive dependencies included** (default: yes) and **SPDX/CycloneDX 1.6+** format for SLSA L3. Also, SBOM not signed/attested separately (only the APK is).  
**Fix**: In `app/build.gradle.kts`, configure CycloneDX task:
```kotlin
tasks.named("cyclonedxBom") {
    // Ensure transitive deps + BOM format 1.6
    includeTransitiveDependencies.set(true)
    bomFormat.set("CycloneDX")
    schemaVersion.set("1.6")
    outputFormat.set("JSON")
}
```
In `release.yml`, also attest the SBOM:
```yaml
- name: Attest SBOM
  uses: actions/attest-build-provenance@v3
  with:
    subject-path: artifacts/in.rahulja.vision202020-v${{ steps.versioning.outputs.version }}-bom.json
```
**Priority**: **P1** — config + one workflow line.  

---

## 9. F-Droid Metadata — scripts/update_fdroid_metadata.py

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — Script pins full 40-char commit SHA (`commit: 98e03f17157680e2a602864491854d3934cec653`), sets `versionName`/`versionCode` from CLI args, `UpdateCheckMode: Tags` with regex, `UpdateCheckData` points to `version.properties`. Validation in `store-publish.yml` enforces schema (categories, license, commit hash format, single build entry).  
**Fix**: None required.  
**Priority**: —  

---

## 10. Version Management — version.properties

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — `version.properties` is single source of truth. `app/build.gradle.kts` falls back to Git (`git rev-list --count HEAD`, `git describe --tags`) when file/env absent. Release workflow updates file, commits, tags, and pushes atomically.  
**Fix**: None required.  
**Priority**: —  

---

## 11. ProGuard/R8 — minifyEnabled, shrinkResources, proguard-rules.pro

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — `isMinifyEnabled = true`, `isShrinkResources = true`. `proguard-rules.pro` covers:
- Glance `ActionCallback` + widget classes
- Manifest entry points (`VisionTimerService`, `VisionTileService`, `BootReceiver`)
- Room `RoomDatabase` + generated `_Impl` + constructors
- WorkManager `InputMerger`, `ListenableWorker`, `impl.**`
- Keeps annotations, InnerClasses, Signature, SourceFile, LineNumberTable
No `-dontobfuscate` or `-dontoptimize` — full R8 optimization active.  
**Fix**: None required.  
**Priority**: —  

---

## 12. Release Automation — workflow_dispatch, atomic push, tag verification, artifact upload

**Verdict**: **PASS**  
**SLSA Level**: 3 ✓  
**Gap**: None — `workflow_dispatch` with `bump` choice (patch/minor/major). Versioning logic computes tag, validates no collision, writes `version.properties`, generates changelog (conventional commits), updates F-Droid metadata, commits locally, tags **locally only**, builds, verifies signature (SHA-256 match), generates SBOM, signs with cosign, attests with SLSA provenance, then **atomic push** (`git push --atomic origin main "refs/tags/$TAG_NAME"`). Artifacts (APK, SHA-256, SBOM, sigstore bundle, in-toto attestation) uploaded to GitHub Release via `softprops/action-gh-release@v3`.  
**Fix**: None required.  
**Priority**: —  

---

## Consolidated Action Plan

| Priority | Area | Change | File |
|----------|------|--------|------|
| **P1** | Build Reproducibility | Add `reproducibleFileOrder = true` + timestamp guard | `app/build.gradle.kts`, `gradle.properties` |
| **P1** | CI Permissions | Add workflow-level permissions lint step | `.github/workflows/permissions-lint.yml` (new) |
| **P1** | SBOM | Configure CycloneDX 1.6 + attest SBOM | `app/build.gradle.kts`, `.github/workflows/release.yml` |
| P3 | Signing Key | Rotate hardcoded SHA-256 to secret | `.github/workflows/release.yml` |

---

## SLSA Level 3 Checklist Mapping

| SLSA L3 Requirement | Status | Evidence |
|---------------------|--------|----------|
| **Source integrity** — branch protection, signed commits | ✓ | Branch protection enforced; `git push --atomic` |
| **Build service** — ephemeral, isolated, parameterless | ✓ | GitHub Actions ubuntu-24.04, no persistent state |
| **Build reproducibility** — deterministic output | ⚠ | Missing `reproducibleFileOrder` explicit + timestamp guard |
| **Provenance** — authenticated, non-forgeable, includes all deps | ✓ | `actions/attest-build-provenance@v3` + cosign |
| **Provenance verification** — consumer can verify | ✓ | In-toto JSONL + sigstore bundle published |
| **Dependencies** — pinned, verified, SBOM | ⚠ | Pinned ✓; SBOM format/attestation gap |
| **Hermeticity** — no network at build time | ✓ | Gradle offline cache via `gradle/actions/setup-gradle`; Robolectric mirrored |

---

**Reviewed by**: Senior Build/Release Engineer (gauntlet-loop)  
**Date**: 2026-12-04  
**Next Review**: After P1 fixes merged + SLSA L3 verification build.