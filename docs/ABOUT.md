# Settings → About (PatronHubDevs About Signature 1.1)

Settings → About opens a dedicated screen (`AboutScreen`). Section order: Application, Device, Technology, What's new, Product website, Publisher website, Copyright.

| Value | Source |
|---|---|
| Version name / build number | `PackageManager.getPackageInfo` (installed app) |
| Application ID | `Context.packageName` at runtime |
| Build type | `BuildConfig.BUILD_TYPE` (app module, passed in via `AboutExtras`) |
| Android version | `Build.VERSION.RELEASE` / `SDK_INT` |
| Technology | Only engines whose version is read from the bundled library: Media3 via `MediaLibraryInfo.VERSION`. smbj exposes no runtime version on Android, so it is **not listed** rather than hard-coded. LibVLC is not used, so it is not shown |
| What's new | `ReleaseNotesCatalog.forVersion(installedVersion)`: exact match only; no match shows "No release notes". Add an entry (and a `CHANGELOG.md` section) with every version bump; a unit test fails if the current `APP_VERSION_NAME` has no entry |
| Publisher | PatronHubDevs IT Services, "Official Website" → `https://patronhubdevs.com` |
| Product website | "Official Product Website" → `https://file-manager.patronhubdevs.com` (assigned by the publisher; `AppAbout.PRODUCT_WEBSITE`). Omitted if blank or not HTTPS. Not verified as online |
| Copyright | `© <current year> PatronHubDevs IT Services. All rights reserved.` (year from the device clock at display time) |

Links open with `ACTION_VIEW` in the default browser (no WebView); only `https` URLs with a host and no credentials pass `AboutLinks.isSafeHttps`.
The screen needs no network. Privacy, open-source licenses and update notes remain in the Settings → About group.
