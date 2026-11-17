# Architecture

Clean Architecture + MVVM, Hilt DI, Coroutines/Flow, Room, DataStore, Compose Navigation.

```
app ─► feature:* ─► core:filesystem ─► core:database ─► core:common
                 └► core:security ───────────────────► core:common
                 └► core:designsystem
```
Features never depend on each other; the `app` module wires navigation via callbacks (`HomeActions`,
`BrowserScreen(onOpenFile, onOpenArchive, onSearch)`), and route arguments are Base64url (`NavArg`).

## Storage abstraction
`FileRef` is an opaque string: absolute path (local), `content://` (SAF / MediaStore item), or `media://kind`
(virtual folder). `BackendRouter` returns a `StorageBackend`:
- `LocalBackend` – java.nio, symlinks never followed on delete, fail-on-collision rename/create.
- `SafBackend` – `DocumentsContract` cursor queries (one query per directory), SAF providers' silent auto-rename is
  detected and turned into an honest `AlreadyExists`.
- `MediaStoreBackend` – read-only virtual folders.
Backends are blocking; callers use an IO dispatcher (`@IoDispatcher`).

## Operations
`FileOperations` (pure engine) → `OperationCoordinator` (app-scoped runner: single job at a time, progress,
cancel, interactive collision prompts, history). Copy: temp sibling → SHA-256 verify → delete-if-overwriting →
rename into place; temp deleted on any failure. Move: atomic same-volume move when available, else copy+verify+delete.
Reports are `OperationReport(succeeded, skipped, failures, cancelled)`; UI text never says "success" if anything failed.

## Archives
`ZipEngine` streams over backend streams (so SAF works). `ZipSafety` validates names; `ZipLimits` bound entries,
total bytes, per-entry bytes and measured compression ratio (counted on bytes actually consumed, not headers).

## Data
Room is metadata only (favorites, bookmarks, recents, history, trash, SMB profiles *without* secrets). The filesystem is
the source of truth; missing targets are handled at read time. No destructive migration fallback.

## Threading / performance
Listings stream in 500-item batches via `channelFlow` on IO; filtering/sorting is a pure function over the raw list so
option changes don't re-read disk; Coil provides downsampled, cached thumbnails; lists use stable keys.

## Verification harness
`tools/jvm-harness/` compiles the Android-free subset (core:common, filesystem engines, security primitives) with `kotlinc`
and runs its tests with real JUnit, so core logic can be verified without Gradle/Android. This is why those units
deliberately avoid Android types (`StorageBackend` interface, `SecretCipher` interface, `FileOperations`, `ZipEngine`).
