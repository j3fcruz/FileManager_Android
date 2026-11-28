# File Manager (PatronHubDevs)

Native Android file manager (Kotlin, Jetpack Compose, Material 3) by PatronHubDevs IT Services.
Package `com.patronhubdevs.filemanager` · minSdk 26 · compile/target SDK 35 (see caveat below).

> ## Status (verified 2026-11-15)
> | Area | State |
> |---|---|
> | Gradle wrapper | **Generated** by real Gradle 8.14.3 (`gradlew`, `gradle-wrapper.jar` sha256 in git) |
> | Pure-JVM core logic (filesystem engines, ZIP, vault, PIN, credentials) | **Compiled and tested: 87/87 pass**, incl. fault injection, 256 MiB files under a 128 MB heap, mutation checks → [docs/TESTING.md](docs/TESTING.md) |
> | Android build (`assembleDebug`, `lintDebug`, release), AndroidX/Compose/Hilt/Room code | **BLOCKED / NOT COMPILED** — the sandbox returns HTTP 403 for Google Maven, Maven Central, Gradle plugin portal and the Android SDK host |
> | Dependency versions in `libs.versions.toml` | **Unverified** (could not reach repositories) |
> | Android UI, SAF, SD/USB, biometrics, Keystore, SMB | **Untested** (no device/emulator/SMB server) |
>
> **UI redesign (Nov 2026):** new design system, 5-tab adaptive navigation, redesigned dashboard/browser/settings/preview — source only, **not yet compiled**; see [docs/UI_REDESIGN.md](docs/UI_REDESIGN.md).
>
> Two real bugs were found by running the code and fixed (ZIP creation always failing on local storage; vault export
> prefixed with the filename). Expect further compile fixes in the Android-only modules on first Gradle sync.

## Build

Requirements: JDK 17+, Android Studio (Ladybug or newer) or command-line Android SDK with platform 35.

```bash
./gradlew :app:assembleDebug                # debug APK  -> app/build/outputs/apk/debug/
./gradlew testDebugUnitTest                 # JVM unit tests (all modules)
./gradlew :app:connectedDebugAndroidTest    # Compose UI tests (device/emulator)
./gradlew lintDebug
./gradlew :app:assembleRelease              # needs signing env vars, see below
```

Release signing reads `PHD_KEYSTORE_PATH`, `PHD_KEYSTORE_PASSWORD`, `PHD_KEY_ALIAS`, `PHD_KEY_PASSWORD`
from the environment. No keys are committed. Without them the release build is unsigned.

**First step on import:** open `gradle/libs.versions.toml`, verify/bump every version to the latest
mutually compatible stable set (AGP, Kotlin, KSP, Hilt, Compose BOM, Room, Media3, smbj).

## Modules

| Module | Responsibility |
|---|---|
| `app` | Application, `MainActivity` (lock gating), navigation graph, manifest |
| `core:common` | `AppResult`/`FileError`, exception mapping, formatters, `NavArg` |
| `core:database` | Room: favorites, bookmarks, recents, operation history, trash metadata, SMB profiles |
| `core:designsystem` | Blue Material 3 theme (light/dark/dynamic), shared states and dialogs |
| `core:filesystem` | Storage backends (local, SAF, MediaStore), copy/move/delete engine, ZIP engine, trash, operation coordinator |
| `core:security` | Keystore cipher, credential store, PIN manager, private vault, settings (DataStore), lock state |
| `feature:home` | Dashboard, trash, favorites |
| `feature:browser` | Directory browser, selection, clipboard, previews |
| `feature:search` | Recursive filename search |
| `feature:archive` | ZIP listing and selective extraction |
| `feature:network` | SMB browsing, upload/download |
| `feature:settings` | Settings, lock screen, private folder |

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/PERMISSIONS.md](docs/PERMISSIONS.md), [docs/SECURITY.md](docs/SECURITY.md).

## Implemented (in source)
Dashboard with real volume stats · SAF folder grants with persisted permissions · MediaStore categories ·
browser with breadcrumbs, history, list/grid, sorting, filtering, hidden files, multi-select · copy/move/rename/
delete/create with collision policy (overwrite/keep both/skip), progress, cancellation, temp-file-then-rename and
checksum verification · ZIP create/list/extract with Zip Slip, bomb and entry-limit protection · previews (text,
JSON, image, PDF, audio, video, APK metadata, safe external-open fallback) · favorites, bookmarks, recents, history ·
app trash with restore · PIN + biometric app lock · authenticated-encryption private folder · SMB client with
Keystore-protected credentials · light/dark/dynamic theme.

## Deferred / known limitations
- **Android modules not compiled; Android behaviour untested** (see status table).
- **No WorkManager / foreground service.** Operations run in an app-scoped coroutine runner; if Android kills the
  process mid-operation the job stops (destinations stay uncorrupted, but it is not resumed).
- **Two storage modes, restrictions never bypassed.** *Optional* All files access (`MANAGE_EXTERNAL_STORAGE`, enabled by the
  user on a Settings screen; shown once, never nagged) gives real full-storage browsing. The SAF *folder access* mode is the permanent
  fallback: on Android 11+ the *root* of Download/internal storage cannot be granted, subfolders can. Other apps' `Android/data`/`Android/obb`
  stay closed either way. See `docs/STORAGE_ACCESS.md`.
- **MediaStore Documents/APK views are best-effort** on Android 11+ (non-media files are only visible if the app created them).
- **SMB share enumeration is not implemented**: you enter the share name. Folder download is not supported (files only).
  SMB code has not been tested against a real server and `smbj` on Android may need dependency/proguard adjustments.
- **Password-protected ZIP is not supported** (java.util.zip cannot decrypt; encrypted entries are rejected with an error).
- **Trash from SAF locations copies into app storage**, and restoring SAF-origin items has no folder chooser yet.
- **SFTP/FTP** not implemented (optional per spec).
- Private-folder files are **not** decryptable after uninstall/clear-data/Keystore invalidation by design.
- `FLAG_SECURE` is applied at launch only when app lock is already enabled (restart after enabling).

## Product notes
- Positioning: privacy-first, offline, no ads/analytics/tracking; network only for user-configured SMB.
- Suggested tiers: **Free** (browse, ops, ZIP, favorites, trash) · **Pro** (private folder, SMB/SFTP, app lock,
  themes). Distribution: GitHub/Gumroad builds with optional All files access. A Play build needs Google's All-files-access declaration (may be refused); remove the two permission lines to ship it SAF-only.
  Licensing/DRM would be a separate layer and is intentionally not in this codebase.

## Versioning and archives
Bump `APP_VERSION_NAME` / `APP_VERSION_CODE` in `gradle.properties` (shown in Settings → About). `tools/make-zip.sh` creates
`PatronHubDevsFileManager-v<version>-b<build>-<commit>-source.zip` plus a `.sha256` from the committed tree. See `CHANGELOG.md`.
