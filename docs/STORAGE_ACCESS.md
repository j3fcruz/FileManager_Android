# Storage access — design and device test plan

## Model
| Mode | When | How files are reached |
|---|---|---|
| **Full storage access** (optional) | User enabled All files access | Real paths via `LocalBackend` (`StorageVolumeInfo.fullRoot`) |
| **Folder access** (permanent fallback) | Permission off, denied or revoked | SAF trees, persisted with `takePersistableUriPermission` (unchanged) |
| **Categories** | Media permission granted | MediaStore |

Routing (`StorageAccess.openVolume`): `AllFilesPolicy.useDirectPath(granted, hasRoot, mounted)` → direct path, else the existing
SAF grant/picker flow. SAF code is untouched and never disabled.

## Code map
- `core/filesystem/fullaccess/StoragePolicy.kt` — pure rules (restricted paths, grant/revoke events, show-once prompt, routing). JVM-tested.
- `core/filesystem/fullaccess/AllFilesAccess.kt` — Android glue: `isExternalStorageManager`, Settings intents, persisted flags, `StateFlow`.
- `StorageVolumes.discover(fullAccess)` — adds `fullRoot` and real `StatFs` statistics per volume.
- `DirectoryRepository` — explains blocked `Android/data|obb` instead of showing "empty".
- `feature/home/StorageAccessScreen.kt` — onboarding + Storage access screen. Entry points: Home card, Settings → Storage.

## Restrictions (not bypassed)
Android/data and Android/obb of other apps (blocked on API 33+, likely on 30–32), the SAF picker's refusal of volume roots and the Download root on
Android 11+, protected system folders, and any USB/vendor volume Android does not expose. No promise of unrestricted access is made anywhere in the UI.

## Device checklist (NOT yet run — fill in after testing)
| # | Scenario | Steps | Expected |
|---|---|---|---|
| 1 | Permission granted | Onboarding → Enable → switch on in Settings → back | Screen shows "Enabled"; Internal storage opens the real root; no picker |
| 2 | Permission denied | Onboarding → Not now | Home works; volume tap opens picker; onboarding never reappears |
| 3 | Revoked | Enable, then switch off in Settings | App restarts or resumes with "Not enabled", one snackbar, volumes fall back to SAF |
| 4 | App restart | Kill app after 1/2/3 | State matches OS; onboarding not shown again |
| 5 | Full browsing | Open root, DCIM, a folder with dot-files; toggle hidden | Listing correct; hidden toggle works |
| 6 | SAF fallback | With permission off, Select folders → DCIM | Browser opens; grant persists after restart |
| 7 | SD card | Insert card; Storage access → SD card | Detected; opens by path (full) or SAF (denied) |
| 8 | USB OTG | Plug drive | Same as SD; if not listed, "Select folders" works |
| 9 | Copy / move / delete | Between two folders, then trash | Files correct; failures reported, selection kept |
| 10 | Selection | Long-press and checkbox in list and grid, in the full-access browser | Same behaviour as before |
| 11 | Restricted | Navigate to Android/data | Explanation message, not an empty folder |
