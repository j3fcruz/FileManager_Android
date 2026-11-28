# Phase 2c: Gradle test and lint fixes (branch `phase2b-remediation`, from 240454b)

Baseline reported by the user's Windows build: `assembleDebug` OK; `testDebugUnitTest` 3 failures in `:core:security`; `lintDebug` 1 error in `:feature:browser`.
The Gradle XML/HTML reports and stack traces were NOT available to me, so the root cause below is diagnosed from the code, not from the traces.

## Root cause of the 3 PinManager failures (diagnosed, not reproduced)
All three tests call `PinManager.verify()`, which re-saves the PIN record over the existing file. `save()` used `File.renameTo(target)` and
treated `false` as an error. On Windows `renameTo` returns false when the target exists; on Linux/Android it overwrites, which is why the
JVM harness and the app never showed it. Tests that only call `setPin` (first write, no existing file) passed, which matches the report.
Classification: portability defect in production code (not a test fixture or Android API problem). PBKDF2 work factor, constant-time
comparison and lockout logic are unchanged; the file format is unchanged.

## Changes
| File | Change | Reason |
|---|---|---|
| core/security/.../AtomicFiles.kt (new) | `replace(tmp, target)` using `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)` with a non-atomic fallback; temp file removed on failure | Defined overwrite semantics on every OS (API 26+ = minSdk) |
| core/security/.../PinManager.kt | `save()` uses `AtomicFiles.replace` | Root cause fix |
| core/security/.../CredentialStore.kt | `put()` uses `AtomicFiles.replace` | Same defect (overwrite of an existing credential); no format change |
| core/security/.../SecurityTest.kt | New `AtomicFilesTest` (5 tests) | Regression: overwrite existing, create new, failure keeps old file, repeated PIN rewrites, credential overwrite |
| feature/browser/.../PreviewScreen.kt | `@OptIn(UnstableApi::class)` on `MediaPlayer` only, plus import | Lint `UnsafeOptInUsageError` for `PlayerView.controllerShowTimeoutMs`; no lint policy change |
| app/.../AppAbout.kt | Removed ineffective `@OptIn(UnstableApi::class)` and its import | Compiler: opt-in had no effect |
| feature/settings/.../AboutModelsTest.kt | `System.getProperty("user.dir") ?: "."` | Nullable platform value handled without `!!` |
| core/filesystem/.../HardeningTest.kt | `parentFile?.mkdirs()` | `File.parentFile` is nullable; no `!!` |
| tools/jvm-harness/run.sh | Added `AtomicFiles.kt` to the source list | Harness compiles an explicit list |
| CHANGELOG.md, docs/REMEDIATION_PHASE2C.md | Notes | Record |

Not changed: `PrivateVault` renames (their targets never exist beforehand), PIN/vault formats, permissions, manifest, app ID, version, signing, dependencies.
Phase 2B fixes S-04, N-02, N-04 are intact (their tests still pass in the harness).
Caveat: the new regression tests pass on Linux both before and after the change, because Linux overwrites on rename. They cannot reproduce the Windows
failure here; the proof is the user's Windows `testDebugUnitTest`.

## Verification status
| Check | Result |
|---|---|
| JVM harness (`tools/jvm-harness/run.sh`, plain Kotlin, Android stubs) | PASS, 173 tests, exit 0 (not a Gradle result) |
| `tools/check-imports.py` | 6 reports (same known heuristic hits) |
| `assembleDebug`, `testDebugUnitTest`, `lintDebug`, `assembleRelease` | NOT RUN: no Android SDK or Maven access in this environment |

Residual risk: the lint fix and warning clean-ups are unverified until `lintDebug` runs. Removing the `@OptIn` in `AppAbout` could surface a lint
`UnsafeOptInUsageError` on `MediaLibraryInfo.VERSION` if that member is unstable in the pinned Media3; if so, restore the annotation there.
`assembleRelease` also needs the `PHD_KEYSTORE_*` variables; without them it builds an unsigned APK (audit B-06).
Rollback: `git revert` the Phase 2c commit.
