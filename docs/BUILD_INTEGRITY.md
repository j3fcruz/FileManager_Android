# Build integrity (Phase 2 / P1) — evidence and remaining steps

Commit base `c31c971` (v1.1.1, build 3). Evidence below is from the authoring sandbox, whose network policy blocks
`services.gradle.org`, `plugins.gradle.org`, `repo.maven.apache.org`, `dl.google.com` and `gradle.org` (HTTP 000/403). Only
`raw.githubusercontent.com` was reachable.

## Actual Gradle results (Gradle 8.14.3 from `/opt/gradle-8.14.3`, JDK 21, no Android SDK)
| Task | Result | Exact blocker |
|---|---|---|
| `testDebugUnitTest` | **NOT RUN** (exit 1) | `Plugin [id: 'com.android.application', version: '8.7.3'] was not found` — Google Maven unreachable |
| `lintDebug` | **NOT RUN** (exit 1) | same |
| `assembleDebug` | **NOT RUN** (exit 1) | same |
| `connectedDebugAndroidTest` | **NOT RUN** (exit 1) | same; also no emulator/device and no Android SDK |

No Gradle result is claimed. The 133-test JVM harness remains a separate, partial check and is not a substitute.

## Wrapper
| Check | Result |
|---|---|
| Project `gradle-wrapper.jar` SHA-256 | `7d3a4ac4de1c32b59bc6a4eb8ecb8e612ccd0cf1ae1e99f66902da64df296172` |
| Same jar in `github.com/gradle/gradle` at tag `v8.14.3` (fetched via raw.githubusercontent.com) | **MATCH** (byte-identical hash) |
| Official checksum published by Gradle (`gradle.org/release-checksums`, `services.gradle.org`) | **UNVERIFIED** — unreachable from the sandbox |
| `distributionSha256Sum` for `gradle-8.14.3-bin.zip` | **NOT ADDED** — no authoritative value could be obtained; none was guessed |

Run `tools/verify-wrapper.sh` (compares against both Gradle-owned sources) and `tools/pin-gradle-distribution.sh` (writes the official
checksum into `gradle-wrapper.properties`) on any machine with internet, or run the manual **Bootstrap build integrity** workflow.

## Dependency verification and locking
- `gradle/verification-metadata.xml`: **NOT GENERATED** (requires resolving every dependency from Google Maven/Maven Central). An empty or
  hand-written file would fail every build, so none is committed. Verification is **not yet active**.
- Dependency locking: **NOT ENABLED**. Lockfiles also need resolution (`--write-locks`), and enabling locking without them adds no protection.
- Command (or use the bootstrap workflow, then review and commit):
  `./gradlew --write-verification-metadata sha256 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`
- Afterwards, optionally: `./gradlew dependencies --write-locks` and add `dependencyLocking { lockAllConfigurations() }`.
- Never relax verification (`--dependency-verification=off` or `lenient`) to get a build through.

## GitHub Actions (written, not executed — no runner available here)
- `.github/workflows/ci.yml` on every push and pull request: wrapper validation → pinned-checksum gate (`tools/check-gradle-pin.sh`) →
  verification-metadata presence gate → JDK 17 (Temurin) → `testDebugUnitTest`, `lintDebug`, `assembleDebug` as separate steps with
  `--dependency-verification=strict` → upload reports and debug APK. A separate job runs `connectedDebugAndroidTest` on an API 34 x86_64
  emulator (KVM) and uploads its reports.
- **CI is expected to fail** at the two integrity gates until `distributionSha256Sum` and `gradle/verification-metadata.xml` are committed.
  That is intentional: the Definition of Done requires both.
- `.github/workflows/bootstrap-build-integrity.yml` (manual): verifies the wrapper, pins the official distribution checksum, writes SHA-256
  verification metadata, and uploads both files as an artifact for review. It commits nothing.
- Actions are referenced by major tag (`@v4`, `@v2`). Pinning to full commit SHAs is recommended once you can resolve them.
- The YAML parses; the workflows have not been run, so step names, runner images and emulator settings are unproven.

## Source changes
None. Application code, versions (1.1.1 / 3), package ID and the 12-module layout are unchanged.

## Phase 2A — missing `androidx.test:core-ktx:1.6.2`
**Root cause (VERIFIED against the official AndroidX release notes, developer.android.com/jetpack/androidx/releases/test):** the catalog used one
version reference, `androidxTest = "1.6.2"`, for two different artifacts. `androidx.test:runner` has a 1.6.2 release (14 Aug 2024), but
`androidx.test:core-ktx` has **no 1.6.2**: its documented versions are 1.6.0, 1.6.1 and 1.7.0 (latest stable). So `androidx-test-core`
(used by `:core:database` and `:core:filesystem` `testImplementation`) pointed to a non-existent artifact version. It is an invalid version,
not a repository, coordinate or network problem (your other dependencies resolve).

| Alias | Before | After |
|---|---|---|
| `androidx-test-core` (`androidx.test:core-ktx`) | 1.6.2 (does not exist) | **1.6.1** (latest 1.6.x, same line as before; 1.7.0 not chosen to avoid an unreviewed minor bump with Robolectric 4.14.1) |
| `androidx-test-runner` (`androidx.test:runner`) | 1.6.2 | 1.6.2 (unchanged) |

Version refs are now `androidxTestCore` and `androidxTestRunner`. No dependency was removed: `core-ktx` is needed for `ApplicationProvider` in the Robolectric tests.
Still unverified (test-only, resolved on first run): `io.mockk:mockk:1.13.13`, `app.cash.turbine:turbine:1.2.0`, `org.robolectric:robolectric:4.14.1`.

**Configuration cache / `GenerateLibraryRFileTask`:** NOT isolated. The original log was not available here and Gradle cannot run in this sandbox. INFERRED:
when an input dependency fails to resolve, the configuration cache can report the failure as a serialization error on tasks that consume that
classpath (such as `generate*RFile`), so it is probably a side effect of the missing artifact. Confirm by rerunning with the fix; if it persists
with `--no-configuration-cache` passing and the default failing, it is a genuine incompatibility and should be diagnosed from that log.
Configuration cache stays enabled in `gradle.properties` until such evidence exists.

**Run on Windows:** `powershell -ExecutionPolicy Bypass -File tools\recover-build.ps1` runs `clean`, `testDebugUnitTest`, `lintDebug`, `assembleDebug`,
`assembleRelease`, `assembleDebugAndroidTest` separately with `--no-configuration-cache`, writes `build-recovery\RESULTS.md` and lists the APKs.
Then generate verification metadata with `.\gradlew.bat --write-verification-metadata sha256 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`
and review it.
