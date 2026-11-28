# Testing — verified status

Evidence lives in `reports/`. Everything below says exactly what was executed and where.

## 1. What was EXECUTED (real compiler, real JUnit)

Environment (`reports/jvm-harness/environment.txt`): `kotlinc-jvm 2.4.21`, OpenJDK 21, JUnit 4.13.2, Hamcrest 1.3,
kotlinx-coroutines-core-jvm, run with **`-Xmx128m`**. Command: `tools/jvm-harness/run.sh`.

The harness compiles the **actual project sources** that do not depend on the Android framework
(`core:common`, the engines in `core:filesystem`, `core:security` crypto/PIN/vault/credential store) plus the tests,
against small Android stubs (`tools/jvm-harness/stubs`). This is a fallback, **not** a replacement for Gradle.

| Suite | Tests | Result |
|---|---|---|
| CommonTest (error mapping, cancellation propagation, NavArg) | 5 | OK |
| FileListProcessorTest (sort/filter/hidden/natural order) | 6 | OK |
| FileOperationsTest (copy/move/rename/delete/create, 4 collision policies, recursion guard, partial failure, cancellation, traversal names, symlink-safe delete) | 18 | OK |
| IntegrityTest (fault injection: corrupt/truncated writes, failed overwrite, cross-volume move fallback, failed source delete, temp cleanup) | 8 | OK |
| LargeFileTest (256 MiB copy & ZIP round trip under 128 MB heap; ~1000:1 bomb refused) | 3 | OK |
| SafTreeIdsTest (SAF volume-id matching) | 3 | OK |
| SelectionModelTest (long-press, checkbox, tap routing, multi-select, retain, op success/failure, duplicate events) | 13 | OK (3 mutants killed) |
| ZipTest (Zip Slip variants, bombs, limits, malformed/truncated, selective extract, conflicts, cancellation, round trip) | 21 | OK |
| CredentialStoreTest (no plaintext, tamper, AAD binding, id traversal) | 6 | OK |
| PinManagerTest (lockout, persistence, fail-closed, no plaintext) | 8 | OK |
| PrivateVaultTest (round trip, tamper, truncation, reorder, header, trailing data, wrong key) | 12 | OK |
| StoragePolicyTest (Android/data & obb rules by API level, own-package, look-alike folders) | 8 | OK (2 mutants killed) |
| AllFilesPolicyTest (grant/deny/revoke events, show-once onboarding, restart sequence, direct-path vs SAF routing) | 6 | OK |
| FullStorageFlowTest (real engine on a volume-root dir: browse, hidden filter, copy/move/rename/delete, blocked-path explanation) | 5 | OK |
| AboutModelsTest (publisher identity, HTTPS-only link rule, dynamic copyright, version↔release-notes mapping incl. gradle.properties, no newer/unrelated notes, support text) | 11 | OK (2 mutants killed) |
| **Total** | **133** | **OK (133 tests)** — `reports/jvm-harness/per-class-results.txt`, `junit-full-run.txt` |

### Mutation checks (are the security tests actually sensitive?)
Each guard was deliberately broken, the suite re-run, then the change reverted:

| Mutation | Caught? |
|---|---|
| Disable `..` path-traversal check | Yes (3 failures) |
| Vault: ignore missing final chunk (truncation) | Yes (1) |
| PIN: accept any PIN | Yes (3) |
| Disable zip-bomb ratio check | Yes (1) |
| Move never deletes source | **Initially NO** → added fault-injection tests → now yes (2) |
| Disable copy checksum verification | **Initially NO** → now yes (4) |
| Never clean temp file on failure | Yes (6) |

## 2. Bugs found by actually running the code (all fixed, with regression tests)
1. **ZIP creation always failed on local storage** — `fsync` was invoked on a stream already closed by `ZipOutputStream` (`SyncFailedException`). Regression: `regression - zip creation on local storage succeeds…`, `created archive is not placed inside itself…` (previously vacuous).
2. **Private-folder export was corrupted** — the decrypted filename chunk was written ahead of the file content. Regression: `regression - export contains only file content, never the filename`.
3. **Test-suite gaps** (not product bugs): move fallback and checksum verification were unexercised → `IntegrityTest`.

Gradle task status (Phase 2): all four tasks (`testDebugUnitTest`, `lintDebug`, `assembleDebug`, `connectedDebugAndroidTest`) were attempted and
failed before compilation on plugin resolution; see `docs/BUILD_INTEGRITY.md`.

## 3. NOT executed — blocked by the environment
Exact blocker: the sandbox's egress policy returns **HTTP 403 to CONNECT** for `dl.google.com`, `maven.google.com`,
`repo.maven.apache.org`, `repo1.maven.org`, `plugins.gradle.org`, `services.gradle.org`, `downloads.gradle.org`, `jitpack.io`
(only npm and PyPI are reachable). There is no Android SDK, no emulator, no device.
Evidence: `reports/gradle-projects-BLOCKED.txt` (`gradle projects` parses settings and the catalog, then fails at
`Plugin [id: 'com.android.application', version: '8.7.3'] was not found`); `./gradlew` fails downloading the distribution.

| Requested | Status |
|---|---|
| `./gradlew projects/test/assembleDebug/lintDebug`, release build | **Blocked** (plugins/SDK unreachable) |
| Dependency audit against official repositories | **Blocked** — versions remain unverified (see below) |
| Room/Robolectric `DatabaseTest`, `BrowserViewModelTest` (MockK, lifecycle), Compose `ComposeUiTest` | Written, **never compiled or run** (need AndroidX/MockK/Robolectric artifacts) |
| Android UI, startup, dashboard, SAF, SD card, USB OTG, theme, biometric, private-folder UI | **Untested** (no device/emulator) |
| Keystore key protection (`KeystoreSecretCipher`), BiometricPrompt failure paths, SAF permission revocation | **Untested** (Android-only); reviewed by reading only |
| SMB (`SmbjClient`, `NetworkViewModel`) | **Untested**; credential *storage* is covered by `CredentialStoreTest` |
| All Android-dependent Kotlin (Compose, Hilt, Room, SAF/MediaStore backends, ViewModels) | **Not compiled at all** |

### All files access (Option B + A) status
- JVM-verified: the pure rules above and the filesystem engine driven as a "full storage" backend. The selection logic was **not changed**.
- NOT executed: `AllFilesAccess` (Environment.isExternalStorageManager, Settings intents, SharedPreferences), `StorageAccessScreen`, the onboarding
  screen, resume re-check, Home/Browse routing, SD/USB behaviour. `AllFilesAccessInstrumentedTest` is written but **not run**. Use
  `docs/STORAGE_ACCESS.md` (device checklist) to verify on hardware.

### About signature (standard 1.1) status
- JVM-verified: the pure rules (`AboutModels.kt`, `ReleaseNotesCatalog.kt`).
- NOT executed: `AboutScreen` rendering, light/dark themes, offline behaviour, opening links in the default browser, `BuildConfig.BUILD_TYPE`,
  `MediaLibraryInfo.VERSION`. `AboutScreenUiTest` is written, **not run**. The website `https://file-manager.patronhubdevs.com` was supplied by the
  publisher; this build does not check or claim that it is online.

### Selection fix status
- JVM: `SelectionState`/`tapAction` fully tested (above). `SelectionGestureTest` (Compose, list + grid long-press, checkbox, tap, layout switch) and `BrowserViewModelTest` selection tests are **written, not run** (need emulator / AndroidX artifacts).

### Search redesign (branch phase5-ui-redesign)
- JVM (run): `SearchRefinementTest`, 13 tests: type filters, sorts, counts, recent-search dedupe/cap/newline stripping/round-trip. Harness total 154, 0 failures.
- Accent contrast: computed offline with a script (every pair >= 4.5:1), not verified on a device.
- Compose: `SearchRefinementUiTest` (chip interaction, accent tokens) **written, not run**. The full `SearchScreen` (focus, IME search, clear button, recents, TalkBack, tablet width) has **no automated UI test yet** because it needs Hilt test wiring.

### First real Gradle result (user-run, Windows)
- `./gradlew assembleDebug` on 640f858 failed in `:feature:home:compileDebugKotlin`: `HowToHint` used `MaterialTheme`/`Row` without imports. Root cause: the import audit script (`/tmp/audit.py`) had been invoked **without file arguments**, so it checked nothing and printed "0 issues". Fixed: imports added, script now ships as `tools/check-imports.py` and defaults to all tracked .kt files. Its 6 remaining reports are `.size` property false positives in files that already compiled under Gradle. It is a heuristic and not a compiler.

### Help & about (branch phase5-ui-redesign)
- JVM (run): `HowToHintPolicyTest` (6) and `HowToContentTest` (5). Harness total **165 tests, 0 failures**. Mutation check: loosening the hint policy made 4 tests fail.
- Compose `HelpAndAboutUiTest` **written, not run** (needs emulator/device): Settings group rows in light/dark, row actions, support row hidden, How to use screen + back, width cap on a 1000 dp window, hint actions in light/dark, non-HTTPS link rejection, dismissal persisted across a fresh repository instance.
- Not automated: full Settings/Home screens and AppNavHost (bottom bar vs rail), because they need Hilt test wiring; a true process-restart test and the real browser launch/no-browser path also need a device. The dismissal test writes the dismissed flag into the debug app's DataStore on the test device.

## 4. Dependency audit status
`gradle/libs.versions.toml` could **not** be verified against Maven. From knowledge only (unverified), the set is intended to be
mutually compatible: AGP 8.7.3 (needs Gradle ≥ 8.9; wrapper is 8.14.3), Kotlin 2.0.21 with the bundled Compose compiler plugin,
KSP 2.0.21-1.0.28, Hilt 2.52, Room 2.6.1, Compose BOM 2024.12.01, Media3 1.5.0, Coil 2.7.0, smbj 0.13.0.
Not used: any archive library (ZIP uses `java.util.zip`; password-protected ZIP is unsupported by design). Run
`./gradlew dependencyUpdates`-style checks or Android Studio's catalog quick-fixes on first sync.

## 5. Run it yourself
```bash
./gradlew testDebugUnitTest lintDebug assembleDebug      # real build (needs network + SDK)
tools/jvm-harness/run.sh                                  # offline JVM subset (needs kotlinc + junit jars; see script header)
```
