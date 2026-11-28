# Changelog

Version lives in `gradle.properties` (`APP_VERSION_NAME`, `APP_VERSION_CODE`). Every delivered archive is named
`PatronHubDevsFileManager-v<version>-b<build>-<commit>-source.zip` (`tools/make-zip.sh`).

## Unreleased (branch phase5-ui-redesign)
- Fix: PIN record and credential saves now overwrite portably (`Files.move`, REPLACE_EXISTING). `File.renameTo` failed on Windows when the file existed, breaking 3 PinManager unit tests there.
- Lint: Media3 `@UnstableApi` opt-in applied to the media player composable only. Removed an ineffective `@OptIn` in AppAbout; fixed two nullable-type warnings in tests.
- Security: lock screen now fails closed. A missing PIN record (`PinCheck.NotSet`) no longer unlocks the app (audit S-04). Decision logic moved to the unit-tested `LockPolicy`.
- Security: vault master key creation is serialized, so concurrent first use cannot create two keys and strand files (audit N-02).
- Sharing: each shared copy goes in its own cache folder, so a later share cannot delete a copy another app is still reading; old copies are removed by age (audit N-04).
- Settings: new "Help & about" group (How to use, Help / Contact support, About). Privacy, licenses and updates moved to "Privacy & licenses".
- New How to use screen (offline, beginner text limited to existing features).
- Home: one-time dismissible "How to use" hint, dismissal stored in DataStore (additive key `howto_hint_dismissed`).
- Private folder row subtitle corrected: it no longer says "protected by your PIN" (the folder has no PIN of its own).
- Home: redundant Settings button removed.
- Search: file-type filter chips with counts, sort menu, clear button, recent searches (local, clearable, stored under a new additive preference key), per-type accent icons, result count announced to screen readers, content width capped on tablets.
- Fix: a superseded search could flip the new search's "searching" state.
- Design system: restrained per-type accent colors (`typeAccent`), contrast computed offline.

## Unreleased (branch phase2-hardening)
- Screenshot protection follows the app-lock setting immediately and is on before the first frame.
- Temporary share copies older than one hour are removed at start; APK preview temp files are unique.
- Operation runner: atomic single-job guard, safe cancellation and state cleanup.
- Removed unused dependency catalog entries.

## 1.3.0 (build 6)
- New: install APKs from the file manager. APK card shows label, package, version, SDK range and signer SHA-256 plus an Install button. Uses `PackageInstaller` sessions streamed from any backend (local, SAF, SMB), so no cache copy. Result snackbar with Open (launches the installed app).
- Permissions: adds `REQUEST_INSTALL_PACKAGES` (reverses the earlier "not requested" decision; documented in docs/PERMISSIONS.md, including the Play restricted-permission note) and a launcher `<queries>` entry for Open. Still no `QUERY_ALL_PACKAGES`. Unexported `InstallResultReceiver`.
- Safety: never silent; user must allow "Install unknown apps" for File Manager and confirm Android's dialog. Signature conflicts are reported, not forced. Install/permission screens do not trigger the app lock on return.

## 1.2.0 (build 5)
- New: "Forgot PIN?" on the unlock screen. 10 single-use backup codes (XXXX-XXXX) reset the PIN. Codes are generated when a PIN is set, shown once (copy / save as .txt), and can be replaced in Settings → Security → Backup codes (requires the current PIN; old codes stop working). Removing the app lock deletes them.
- Security: codes stored only as salted PBKDF2-HMAC-SHA256 hashes in a Keystore-encrypted record (`security/recovery.bin`); constant-time compare; 5 free attempts then escalating persisted lockout; a spent or invalid code is indistinguishable; an invalid new PIN never consumes a code.
- UI: unlock screen redesigned per the PatronHubDevs login reference (logo, "Unlock File Manager", PIN with show/hide, Forgot PIN?, Unlock, Unlock with Biometrics, offline note, "Secured by PatronHubDevs IT Services"). The reference's vault selector / "remember vault" do not apply to this app and are omitted.
- Includes the 1.1.2 fixes below (icon, name, lint, Windows tests, picker no longer relocks).

## 1.1.2 (build 4)
- Fix: adding/exporting a file in the Private folder (and Network upload/download) no longer sends you back to the PIN screen. The system picker leaving the app is treated as a one-time, 3-minute-bounded exception to auto-lock; leaving the app any other way still locks as configured.
- Fix: lint `UnsafeOptInUsageError` in PreviewScreen. The Media3 opt-in now uses `androidx.annotation.OptIn` (explicit `annotation-experimental` 1.4.1) instead of `kotlin.OptIn`, which also removes the "has no effect" compiler warning.
- Fix: same Media3 opt-in lint error in `AppAbout` (`MediaLibraryInfo.VERSION`).
- Fix: two core:filesystem unit tests no longer fail on Windows (path-separator in the test fake; read-only directory flag is ignored on Windows).
- New launcher icon (adaptive + themed monochrome) from the supplied "folder + shield" artwork; legacy `drawable/ic_launcher_*` vectors removed.
- Display name is now "File Manager" (launcher label, Home title, lock prompt, About, Storage access text). Package ID, publisher and product website are unchanged.
- About screen re-verified against PatronHubDevs About Signature 1.1; release notes added for 1.1.2.

## 1.1.1 (build 3)
- Official PatronHubDevs About signature (standard 1.1): application, device and technology information, version-specific release notes,
  official product website (https://file-manager.patronhubdevs.com) and publisher website (https://patronhubdevs.com), dynamic copyright.

## 1.1.0 (build 2)
- Optional All files access (`MANAGE_EXTERNAL_STORAGE`) with permanent SAF folder-access fallback; Storage access screen; one-time onboarding.
- Explains blocked `Android/data` / `Android/obb` instead of showing an empty folder.
- Settings → About: version and build, package, device/Android info, "Copy app info".
- Fix: first settings change no longer switches dynamic color on.
- Versioned archive naming and single-source app version.

## 1.0.0 (build 1)
- Initial release: browser, selection, ZIP, trash, private folder, SMB, SAF/MediaStore, Material 3 redesign.
