# Phase 4 — Continuous Engineering Operating Model
File Manager 1.1.1 (build 3). Written 2026-11-17 against commit 3be9cbc.

**Assumptions (correct me; each one changes the plan):** one maintainer (you) with occasional help; no telemetry today; the app is offline-first and handles
user files, so data sensitivity is high but no accounts or server exist; budget is small (free-tier CI, no paid scanners); channel undecided (Play vs Gumroad-style sideload).
**No baselines exist yet.** Every threshold below is a *proposed starting gate*, to be replaced by measured values after the first 4 releases.

## 0. Findings that change the roadmap now
1. **Target SDK is behind Play policy.** The app targets API 35. Per the [Android target-sdk page](https://developer.android.com/google/play/requirements/target-sdk) (updated 2026-10-28), new apps and *updates* must target **API 36** since 2026-08-31; the extension ran to 2026-11-01 and has passed. If you plan Play, a 1.1.x update cannot be published as is. Confirm the date for your account in Play Console. Sideload is not affected.
2. **MANAGE_EXTERNAL_STORAGE is policy-gated on Play** (the [all-files-access declaration](https://support.google.com/googleplay/android-developer/answer/10467955)); a file manager is a permitted core use, but you must pass the declaration review. Keep the SAF fallback, which already exists.
3. Nothing has been built under Gradle yet (Phase 2A/3). Every automation below is blocked until `tools\recover-build.ps1` succeeds once.

## 1. Roadmap (24 months, ordered by dependency, not by date)
| Horizon | Work | Exit criterion |
|---|---|---|
| **0–1 month** | First green Gradle build; commit verification metadata, Room schema, wrapper checksum; decide S-04, S-02/S-03, R-01 | CI green on `main`; no open High without owner |
| **1–3 months** | Raise target to **API 36** on a branch: audit behavior changes (edge-to-edge, predictive back, large-screen/orientation rules, foreground-service types), fix, test API 26/30/33/36 on real devices; add crash reporting (opt-in) | Target 36 build passes device matrix |
| **3–6 months** | First external release (decide channel); staged rollout; dependency bot; SBOM per release | One release with signed artifact, hash, SBOM, rollback tested |
| **6–12 months** | Foreground service for long ops (R-01); vault re-auth and key-bound biometric (S-02/S-03) with migration; baseline performance metrics; Baseline Profile only if startup p95 proves a problem | Measured baselines recorded |
| **12–18 months** | Target-SDK adoption for the *next* Play year within 3 months of its stable release; AGP/Kotlin major upgrade cycle; encrypted-vault key rotation drill | Upgrade done before the Play deadline, not at it |
| **18–24 months** | Review module count (merge modules that never change independently); pen test by a third party before any paid-tier launch | Pen-test report, Highs closed |

## 2. Toolchain and dependency policy
- **Cadence:** evaluate Gradle/AGP/Kotlin/Compose BOM once per quarter; adopt a release only after it has been out ≥2 weeks and the official AGP–Gradle–Kotlin–JDK compatibility tables allow it. Never adopt on the day of release.
- **Pinned:** Gradle wrapper with `distributionSha256Sum`; JDK 17 (Temurin) in CI and local, noted in `gradle.properties`/README; AGP, Kotlin, KSP, Hilt versions only in `libs.versions.toml`. No dynamic (`+`, `latest`) versions (CI check exists).
- **Dependencies:** `gradle/verification-metadata.xml` committed (SHA-256, regenerated per upgrade PR and reviewed in the diff); `google()`/`mavenCentral()` only, `content` filters on repositories; no JitPack unless justified in an ADR. Lockfiles optional; skip them while verification metadata is in place (avoid double maintenance).
- **Upgrade PR rules:** one concern per PR; run unit + lint + androidTest on API 26 and the newest; update the changelog; keep a revert-ready commit.
- **Licenses/SBOM:** CycloneDX Gradle plugin output attached to each release (free, one plugin). Allowed licenses: Apache-2.0, MIT, BSD; anything else needs an ADR. **Do not** add paid scanners.
- **Removal rule:** any catalog entry unused for one release is deleted (as done in Phase 2).

## 3. CI/CD and provenance
```
PR -> GitHub Actions (read-only token, pinned action SHAs) -> wrapper+verification gate -> unit tests -> lint -> assembleDebug -> dependency diff + manifest/permission diff (fails on new permission) -> secret scan
tag vX.Y.Z (protected, signed tag) -> release workflow in a protected Environment (manual approval) -> signing key from the Environment secret or local-only signing -> AAB/APK + SHA-256 + SBOM + mapping.txt -> GitHub artifact attestation -> draft release
```
- **Signing:** recommended for a solo maintainer: **sign locally** with an offline keystore (backed up in two places), CI builds unsigned artifacts only; moving the key into CI needs an explicit decision. If on Play, enroll in **Play App Signing** so a lost upload key is recoverable.
- **Least privilege:** workflows default `permissions: contents: read`; only the release job gets `id-token`/`attestations` write. No third-party actions without SHA pinning.
- **Failure handling:** red CI blocks merge; a flaky test is quarantined within 1 week with an issue, never silently retried more than once. **Human override:** the maintainer can merge/release by hand, recorded in the changelog.
- **Reproducibility:** the target is "same inputs, same hash" for the unsigned APK; verify once with two clean builds and record the result before claiming it.

## 4. Security cadence and runbooks
| Cadence | Activity |
|---|---|
| Every PR | Secret scan, manifest/permission diff, dependency diff, lint |
| Monthly | Dependency vulnerability check (OSV/GitHub Dependabot alerts, free); Android security bulletin skim for relevant platform changes |
| Per release | Threat-model delta (what new data, intent, permission, network path?), exported-component re-check, release checklist (Phase 3 gates) |
| Yearly | Full self-audit; third-party pen test before any commercial launch |
| On change to vault/crypto/auth | Mandatory second review (external or a checklist-driven self-review after 24 h) |

**Runbooks (one page each, in `docs/runbooks/` when written):** (1) vulnerability report received — acknowledge in 3 days, triage, fix, disclose; add `SECURITY.md` and a contact address; (2) signing-key compromise — revoke via Play (if enrolled), rotate, re-sign, notify; (3) bad release — halt rollout, ship a fix with a higher versionCode (Android cannot downgrade), communicate; (4) data-loss report — stop rollout, reproduce, preserve logs the user volunteers, recovery guidance.

## 5. Device / API compatibility strategy
Support floor API 26. Real-device matrix (minimum): API 26 or 28 (low-RAM), 30 (scoped-storage and all-files transition), 33 (media permissions and Android/data blocking), the newest stable (target). Include one Samsung and one Xiaomi/Oppo-class device (aggressive background kills and custom pickers), one tablet or foldable, one device with a removable SD card/USB OTG. Review the floor yearly using Play Console install share (or your own sideload feedback); raise minSdk only when a version falls under a threshold you set (suggest <2% of installs) and write an ADR. Emulators supplement but do not replace real devices.

## 6. Data, migration, backup, keys
- **Room:** commit `schemas/` and add a migration test per version bump (`MigrationTestHelper`); never `fallbackToDestructiveMigration` in release.
- **Backups:** disabled by design (`allowBackup=false`, extraction rules exclude all). Vault export is a user-driven action only. Re-assess if users ask for backup; the vault must stay out of cloud backup unless it is encrypted with a user-held key.
- **Keys:** Keystore-backed. Rotation design (S-02/S-03): versioned key wrapping header so old vaults are re-wrapped lazily; run a recovery drill (kill app mid-rotation) before shipping it.
- **Retention/deletion:** trash auto-purge period is user-visible; Settings must offer "wipe vault and app data"; temp copies purged (done: 1 h).
- **Recovery drill:** once per release touching storage: upgrade from the previous release with a populated vault and trash, verify no loss.

## 7–8. Reliability and observability (privacy-first)
Default is **no telemetry**. Proposed: Play vitals (free, aggregated, no code) if on Play; plus an **opt-in** crash reporter that sends stack traces and app version/API level only, never file names, paths, SMB hosts or content. A local "export diagnostic report" action that the user can attach manually is the zero-infrastructure alternative and fits the privacy-first positioning; choose this first. Any collection needs a privacy-policy line and the Play data-safety form to match.

| Metric | Source | Starting gate (to be calibrated, no baseline yet) | Owner | Action on breach |
|---|---|---|---|---|
| CI success rate on `main` | GitHub Actions | ≥ 90% over 30 days | maintainer | fix or quarantine within a week |
| Build duration | CI logs | alert at +50% vs the 4-release median | maintainer | investigate cache/deps |
| Test flakiness | CI re-run count | 0 tolerated >1 week | maintainer | quarantine + issue |
| Dependency risk age | monthly OSV check | no known High/Critical unresolved >30 days | maintainer | upgrade or ADR exception |
| Crash-free sessions | Play vitals/opt-in reporter | use Play's bad-behavior thresholds as the floor (consult Play Console for the current values) | maintainer | halt rollout |
| ANR rate | Play vitals | same | maintainer | halt rollout |
| Startup p50/p95 (cold) | Macrobenchmark on fixed devices | record baseline in release 1; gate = no >20% regression | maintainer | profile before merging |
| APK/AAB size | CI artifact | record baseline; flag +10% | maintainer | check R8 and resources |
| Battery/background | manual test of long copy on a device | record only; investigate regressions reported | maintainer | review service design |
| Staged rollout health | Play Console | advance 5% → 20% → 50% → 100% only if the above hold for 48 h each | maintainer | halt/rollback |

## 9. Release, staged rollout, rollback
Checklist per release: version bump + changelog → CI green → permission/manifest diff reviewed → device matrix subset passed → signed artifact verified (`apksigner verify --print-certs`, SHA-256 recorded) → SBOM + mapping stored privately → rollout 5% → monitor 48 h → continue. Rollback = halt rollout + publish a fixed build with a higher versionCode; remote kill-switch/feature flags only for *non-security* features and only via local settings (no server exists, so none is proposed). Release approval: maintainer, using a written checklist; a second reviewer for vault/crypto/permission changes.

## 10. Quality evolution
Keep the JVM pure-logic harness (fast, runs without Android) and move it into Gradle `test` once the build works. Add in order: Room migration tests; Compose UI tests for the selection/long-press regressions and About; permission-flow instrumented tests (all-files granted/revoked, SAF fallback); accessibility checks (TalkBack labels, 48 dp targets, font scale 200%); a monkey/fuzz run on file operations with random names (unicode, long paths, collisions); macrobenchmark only after a performance complaint or baseline need.

## 11. Technical debt register
| ID | Item | Impact | Risk | Effort | Owner | Review |
|---|---|---|---|---|---|---|
| TD-1 | targetSdk 35 vs Play 36 | blocks Play updates | High (distribution) | M | maintainer | now |
| TD-2 | No Gradle build ever verified | everything unverified | High | S–M | maintainer | now |
| TD-3 | S-04 fail-open lock | auth bypass | High | S | maintainer | now |
| TD-4 | S-02/S-03 vault auth/key binding | data exposure on unlocked device | High | M–L | maintainer | 3 mo |
| TD-5 | No Room schema baseline | upgrade risk | High | S (needs build) | maintainer | now |
| TD-6 | No wrapper checksum, verification metadata | supply-chain | Medium | S | maintainer | now |
| TD-7 | R-01 no foreground service | long ops killed in background | Medium | M | maintainer | 6 mo |
| TD-8 | S-05 SMB encryption unverified | wrong security claim | Medium | S | maintainer | 3 mo |
| TD-9 | 12 modules for a solo project | build time/complexity | Low | M | maintainer | 12 mo |
| TD-10 | No crash/ANR visibility | blind to field failures | Medium | S–M | maintainer | 3 mo |
| TD-11 | Androidtests never run | UI regressions unseen | Medium | S | maintainer | now |

## 12. Ownership
Solo: you hold every role (release approver, security triage, on-call). Mitigations: a written checklist per release, a second pair of eyes (contractor or peer) before vault/crypto/auth changes and before launch, key backups held by two places, and a documented bus-factor note (where the keystore, Play account and domain recovery are) stored outside the repo.

## 13. Cost and complexity
Free-tier only: GitHub Actions, Dependabot, CycloneDX plugin, Play vitals, optional opt-in reporter. Cost is mostly time: roughly weeks, not days, for the first-year items TD-1/2/5/6 plus device purchases (one low-end and one Samsung-class device are the best spend). Skip until justified: a server-side telemetry stack, certificate pinning (no first-party endpoint exists), paid SAST/DAST, feature-flag services, a dedicated build farm, Baseline Profiles. Re-evaluate when users or revenue need it.

## 14. Quality gates summary
Merge: CI green + permission diff clean. Release: Phase 3 gates all PASS for the defined scope (artifact hash, signing identity, device matrix, upgrade/recovery test, no open High without recorded owner acceptance). Never claim Play approval, MASVS compliance or "zero vulnerabilities".
