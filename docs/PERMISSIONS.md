# Permissions

| Permission | Why | When |
|---|---|---|
| `READ_MEDIA_IMAGES/VIDEO/AUDIO` (API 33+) / `READ_EXTERNAL_STORAGE` (≤32) | Show Images/Videos/Audio categories via MediaStore | Runtime, only when the user opens that category |
| `MANAGE_EXTERNAL_STORAGE` (API 30+) — **optional** | Browse shared storage by direct path ("All files access") | Never automatic: the user enables it on the Storage access screen or the one-time onboarding; granted on an Android Settings screen |
| `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=29`) — **optional** | Legacy equivalent of full access on API 26–29 | Runtime dialog, only after the user taps Enable |
| `INTERNET` | SMB connections to servers the user configures | Only used by `feature:network` |
| `USE_BIOMETRIC` | Optional biometric unlock | Only if enabled |
| `REQUEST_INSTALL_PACKAGES` | Install an APK the user opens in the app (PackageInstaller) | Only when the user taps **Install** on an APK; Android also requires the user to allow "Install unknown apps" for File Manager and confirm each install |
| `<queries>` launcher intent | Resolve launcher apps so **Open** works after an install | No runtime effect; not `QUERY_ALL_PACKAGES` |

**Not requested:** `QUERY_ALL_PACKAGES`, location, contacts, notifications.

### Installing APKs
- Flow: APK card (name, package, version, SDK range, signer SHA-256) → **Install** → (first time) Android's "Install unknown apps" screen → Android's own install dialog → result snackbar (with **Open**).
- The APK is streamed from its backend into a `PackageInstaller` session: no cache copy, works for local, SAF and SMB files. Nothing installs without the user's confirmation in the system dialog.
- Updates must be signed with the installed app's key; a mismatch is reported as a conflict, not forced.
- Play Store: `REQUEST_INSTALL_PACKAGES` is a restricted permission that needs a Play declaration and a core-purpose justification; as far as I know file management is an accepted purpose, but this has not been submitted or reviewed. Outside Play (Gumroad/GitHub APK) there is no review. If Play refuses it, remove the `<uses-permission>` line and the Install button; the APK card then stays metadata-only.

## All files access is optional (Option B) with SAF as the permanent fallback (Option A)
- Declared in the manifest, **never required**. With it off, every feature keeps working through SAF and MediaStore.
- The permission is checked with `Environment.isExternalStorageManager()` on API 30+ and re-read on every resume, so
  a grant or revocation done in Android Settings is picked up immediately.
- The onboarding screen is shown **once** (recorded the moment it is displayed). Declining, pressing back, or being
  revoked later never triggers another automatic prompt; the user can always use **Storage access**.
- Play Store: `MANAGE_EXTERNAL_STORAGE` needs a Permissions Declaration Form with a file-manager core-use justification and
  can be rejected. Distribution outside Play (Gumroad/GitHub APK) has no such review. If a Play build is refused, remove the
  two `<uses-permission>` lines; the app then behaves as SAF-only (the UI shows "Not enabled" and the Enable action simply opens
  app settings). This has not been submitted or reviewed by Google.
- Not bypassed: other apps' `Android/data` and `Android/obb` stay closed on newer Android versions even with All files access.
  The app explains this instead of showing an empty folder (`StoragePolicy`).

## Three storage classes (shown distinctly in UI/docs)
1. **Private app storage** – `filesDir` (trash, vault). Not accessible to other apps. Vault contents are encrypted; trash is not.
2. **User-selected SAF locations** – access only where the user granted; revocable in-app.
3. **General shared storage** – reached through MediaStore or SAF, or by direct path **only while the optional All files access is granted** (`core/filesystem/fullaccess`).
