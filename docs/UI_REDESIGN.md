# UI redesign — what changed and what is verified

Scope: presentation layer only. No change to the filesystem engine, repositories, database schema,
security controls, SAF handling or permissions. One default changed: `AppSettings.dynamicColor` is now
`false` (brand blue by default; dynamic color remains a setting).

## Verification status (be precise)
| Item | Status |
|---|---|
| Kotlin syntax of every edited/new UI file | **Checked** with kotlinc 2.4.21 parser (no syntax errors) |
| Missing-import audit (`/tmp`-style heuristic script over edited files) | **Run**, 0 real findings (2 false positives on `Formatters.size(`) |
| JVM core tests after the change | **90/90 pass** (UI code is not part of that harness) |
| Compilation of the Compose code (`./gradlew assembleDebug`) | **NOT run here** — Gradle/Maven hosts are blocked in the sandbox. Expect possible compile fixes. |
| Light/dark visual check, tablet/landscape, TalkBack, emulator screenshots | **Not done** (no emulator) |
| Compose UI tests | Existing ones untouched, **not run** |

## Design system (`core:designsystem`)
- `Tokens.kt`: `Spacing`, `IconSize`, `Dimens` (touch target, grid cell, breakpoints), `Elevation`, `AppShapes` (4/8/12/16/24 dp), `SemanticColors` (success/warning, light+dark).
- `Theme.kt`: professional-blue light/dark schemes with neutral surface containers, full typography scale, shapes, semantic colors via `LocalSemanticColors`; dynamic color optional.
- `AppComponents.kt`: `AppTopBar`, `BrandMark`, `SectionHeader`, `StorageOverviewCard`, `StorageCategoryItem`, `FileListItem`, `FileGridItem`, `BreadcrumbBar`, `SettingsGroup`, `SettingsItem`, `SettingsSwitchItem`, `SettingsDivider`, `FileOperationDialog`, `OperationProgressBar`, `isWideLayout()`. Existing `EmptyState`/`LoadingState`/`ErrorState`/`ConfirmDialog` kept.

## Screens
- **Shell** (`app/AppNavHost.kt`): bottom bar on compact windows, navigation rail at >= 600 dp; five tabs Home / Browse / Recent / Favorites / Settings. Detail screens are full screen. No new dependency (width from `LocalConfiguration`, not window-size-class).
- **Home**: brand header with Search and Settings; storage cards with real usage; 6 categories (Images, Videos, Audio, Documents, Downloads, APKs); quick access (Favorites, Trash, Private folder, Network); recents (+ See all); granted folders; bookmarks. Permission/SAF flows moved unchanged into `StorageAccess.kt`.
- **Browse** (new tab) and **Recent** (new tab, last 100 opened files).
- **Browser**: breadcrumb trail with chevrons, consistent rows (type · size · date), always-visible tick boxes, selection highlight, operation progress strip with cancel, paste bar names count and destination, delete/trash dialogs state count and source, conflict dialog Replace / Keep both / Skip / apply-to-all.
- **Settings**: grouped Appearance, File management, Security, Network, About with switches and radio-choice dialogs (theme, default sorting, auto-lock).
- **Preview**: top bar with size/date, File information, Share, Open with. Local files outside FileProvider paths are copied (<= 256 MB) to cache instead of crashing.

## Not implemented / deferred (honest list)
- Grid-size setting (no stored preference exists; would need a DataStore key).
- Pull-to-refresh and skeleton loading (spinner/empty/error states only).
- Custom navigation transitions (framework defaults used).
- Home search starts from the first granted folder (scoped storage has no global search); with no grant it says so.
- Search, Network and Archive screens keep their old layouts except where shared components apply (Archive, Vault top bar).
- Licenses dialog is a summary, not full license texts.
- No emulator screenshots.
