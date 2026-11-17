# Permissions

| Permission | Why | When |
|---|---|---|
| `READ_MEDIA_IMAGES/VIDEO/AUDIO` (API 33+) / `READ_EXTERNAL_STORAGE` (≤32) | Show Images/Videos/Audio categories via MediaStore | Runtime, only when the user opens that category |
| `INTERNET` | SMB connections to servers the user configures | Only used by `feature:network` |
| `USE_BIOMETRIC` | Optional biometric unlock | Only if enabled |

**Not requested:** `MANAGE_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, `REQUEST_INSTALL_PACKAGES`,
location, contacts, notifications.

## Why no `MANAGE_EXTERNAL_STORAGE`
Google Play restricts it to apps whose *core* purpose requires broad access, and reviewers scrutinize it. This app
instead uses the Storage Access Framework (user-granted trees, persisted with `takePersistableUriPermission`) and
MediaStore. A future "full access" capability, if ever added for a non-Play build, must be isolated behind its own
module and flavor and never enabled by default.

## Three storage classes (shown distinctly in UI/docs)
1. **Private app storage** – `filesDir` (trash, vault). Not accessible to other apps. Vault contents are encrypted; trash is not.
2. **User-selected SAF locations** – access only where the user granted; revocable in-app.
3. **General shared storage** – reached only through MediaStore or SAF; never via raw paths.
