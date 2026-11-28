# Phase 3 — Release Candidate Validation Report

**Decision: NOT YET CERTIFIABLE.** No build artifact exists, so no installable candidate could be tested. This is a source-level pre-certification only.
Independence caveat: the same assistant wrote the code and ran these checks, so this is not an independent certification.

## A. Candidate identity
| Item | Value |
|---|---|
| App / package | File Manager / `com.patronhubdevs.filemanager` |
| Version | 1.1.1 (versionCode 3) |
| Source commit | `e2ec08479f712d838d0a8d306c12fae6cdbb14b5` (branch `phase2-hardening`, tree clean) |
| Source ZIP SHA-256 | `88660efe8c57a04f835e87131c8afe115e3305f118e47b062b39eb041a9b499e` (`PatronHubDevsFileManager-v1.1.1-b3-e2ec084-source.zip`) |
| APK/AAB hash, signing cert fingerprint | **None — no artifact built** |
| Intended scope | Android 8.0 (API 26) to 15 (API 35), Play or sideload (not decided) |

## B. Toolchain / provenance
Wrapper pins Gradle 8.14.3 (no `distributionSha256Sum`), compileSdk/targetSdk 35, minSdk 26. Dependency locking and verification metadata: absent. Room schema baseline: absent.
Gradle execution: BLOCKED (plugin resolution fails in this sandbox). Reproducibility: NOT RUN. Environment: Linux sandbox, kotlinc 2.4.21 JVM harness only.

## Tests run (all on source, commit e2ec084)
| ID | Objective | Procedure | Expected | Observed | Result | Severity if failed |
|---|---|---|---|---|---|---|
| T-01 | Pure-logic regression | `tools/jvm-harness/run.sh` | all pass | 141 tests, 0 failures | PASS (JVM only, not Gradle) | - |
| T-02 | Exported components | read merged-source manifest | only launcher exported | 1 activity exported (launcher); FileProvider `exported=false`, `grantUriPermissions=true`; no services/receivers | PASS (source manifest, not merged manifest) | - |
| T-03 | Backup | manifest + rules | no cloud/device backup of app data | `allowBackup=false`, extraction rules exclude root/file/database/sharedpref | PASS (source-level) | - |
| T-04 | Cleartext | manifest, grep `http://` | none in prod code | `usesCleartextTraffic=false`; only `http://` hits are negative tests | PASS (no network security config file; SMB is non-HTTP and not covered by it) | - |
| T-05 | Secrets in repo | regex scan of tracked files | none | 0 matches; signing read from env vars | PASS (pattern scan only, not exhaustive) | - |
| T-06 | Release/debug separation | read `build.gradle.kts` | minify+shrink on, debug suffix | release minify and shrinkResources on; debug uses `.debug` suffix; unsigned if keystore env missing | PASS (source-level) | - |
| T-07 | WebView/JS bridge | grep | none | no WebView; About opens https only in system browser | PASS | - |
| T-08 | Sensitive logging | grep `Log.d/v/i` | none | 0 occurrences | PASS | - |
| T-09 | Permission set | manifest | minimal and justified | MANAGE_EXTERNAL_STORAGE (core feature, needs Play declaration if on Play), READ_MEDIA_*, INTERNET, USE_BIOMETRIC | NEEDS REVIEW | Medium |

## C–F. Functional, device/API, performance, reliability
All **NOT RUN** (no artifact, no emulator, no device): install/upgrade/uninstall, onboarding, All-files permission flow and revoke, SAF fallback, file operations, process death, low storage, configuration changes, rotation, locales, startup/jank/memory/battery/APK size, TalkBack and contrast. No real-device or emulator result exists for any API level. Mark every API level untested.

## D. Security and privacy
- Not tested: intent spoofing, URI-grant traversal against the built app, PendingIntent behavior, task hijacking, FLAG_SECURE in recents, clipboard, vault encryption at rest, key handling, SMB/network behavior (S-05 encryption claim unverified), R8 mapping and keep rules.
- Known open findings (from Phase 1/2, not fixed): **S-04** app lock unlocks when no PIN set (High); **S-02/S-03** vault lacks its own re-authentication and biometric is not key-bound (High); **R-01** no foreground service for long jobs (Medium).
- Fixed in source but not device-verified: S-01 (FLAG_SECURE), S-06 (share cache purge), R-02 (operation guard).
- No MASVS claim is made.

## E. Data migration and recovery
NOT RUN. No Room schema baseline exists, so migration testing from 1.1.0 to 1.1.1 is not possible. Backup/restore: backups disabled by design, restore behavior untested.

## G. Failed / blocked / untested
BLOCKED: every Gradle task (unit tests, lint, assemble, dependency report, manifest merger, APK inspection, signing verification). NOT RUN: all of C–F. Open High findings: S-04, S-02/S-03.

## H. Known limitations
Gradle and distribution checksums unpinned; no dependency verification or lockfile; no crash/ANR reporting; no rollback owner or staged-rollout plan; privacy and data-safety declarations not prepared.

## I. Distribution readiness
Not ready. Play distribution would additionally need the All-files-access declaration (MANAGE_EXTERNAL_STORAGE) and a data-safety form; Play approval is not claimed.

## Gate status
| Gate | Status |
|---|---|
| No unresolved Critical | No Critical identified, but runtime is untested |
| High fixed or risk-accepted | **FAIL** (S-04, S-02/S-03 open, owner decision pending) |
| Auth/authz tested | NOT RUN |
| Release variant free of debug/secrets | Source-level PASS only |
| Signing identity and provenance | **BLOCKED** (no artifact) |
| Upgrade/backup/recovery tested | NOT RUN |
| Device/API support evidenced | NOT RUN |
| Crash monitoring and rollback owner | NOT DEFINED |

## J. Decision: NOT YET CERTIFIABLE
Path to certification, in order: (1) run `tools\recover-build.ps1` on Windows and get `testDebugUnitTest`, `lintDebug`, `assembleDebug`, merged-manifest output; (2) commit verification metadata and the Gradle checksum; (3) decide S-04, S-02/S-03, R-01; (4) build a signed release locally with your own keystore (never share it) and record `apksigner verify --print-certs` and SHA-256; (5) execute the device matrix on at least API 26, 30, 33 and 35 on real hardware; (6) set up crash reporting and a rollback owner.
