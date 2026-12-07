# Architecture

This document describes the current Android application structure after the controller-module extraction. The older step-by-step extraction proposal is retained as history in [`REFACTOR_PLAN.md`](REFACTOR_PLAN.md); this file is the current architectural reference.

## Gradle modules and dependency direction

The Android build has seven modules:

| Module | Plugin / responsibility | Depends on |
|---|---|---|
| `:app` | Android application, Compose UI, Android framework adapters and wiring | All runtime modules |
| `:core:model` | Platform-neutral models, messages, path/filter helpers and domain logic | — |
| `:core:probe` | Platform-neutral media-integrity probing algorithms | `:core:model` |
| `:core:scan` | Folder enumeration, picker listing and scan-cache logic | `:core:model` |
| `:core:transfer` | Transfer engine, transfer hub/coordinator and transfer events | `:core:model` |
| `:data:store` | JVM persistence, JSON codecs, preferences and undo bookkeeping | `:core:model`, `:core:probe` |
| `:core:controller` | Platform-neutral application controllers and their ports | `:core:model`, `:core:scan`, `:core:transfer`, `:data:store` |

The intended direction is inward: application/UI code may assemble domain modules, but pure-JVM modules do not depend on `:app` or Android/AndroidX. `:core:controller` is configured with `java-library` and `org.jetbrains.kotlin.jvm`; it must never acquire an Android plugin or an `:app` project dependency.

```text
:app (UI + Android adapters + AppGraph wiring)
 ├── :core:controller ──┬── :core:model
 │                      ├── :core:scan
 │                      ├── :core:transfer
 │                      └── :data:store ── :core:probe ── :core:model
 ├── :core:probe
 ├── :core:scan
 ├── :core:transfer
 └── :data:store
```

## Controller ownership

`SortViewModel` is the Android-facing facade. `SortViewModelWiring.kt` constructs the controllers from `AppGraph`, supplies Android adapters and lifecycle callbacks, and bootstraps the restored app state.

The domain controllers live in `android/core/controller/src/main/kotlin/com/mohammadjafari/sortview/core/controller/`:

- `AppSettings` owns config restoration, config writes and user-facing settings state.
- `ScanController<T>` owns scanning, scan-cache coordination and external-change refresh. Its generic thumbnail result lets app code use `Bitmap` without putting that Android type in this module.
- `ThumbnailCacheController` owns the thumbnail-cache confirmation and clear workflow.
- `UndoController` owns transfer events, enqueueing and undo-batch bookkeeping; `UndoRestorer` contains the filesystem restore and list reconciliation.
- `CategoryController` owns category CRUD, selection sends and menu state. Android image decode/encode is behind `AvatarImagePort`.
- `CategorySetController` owns saved-set dialogs, merge/replace and import/export workflows.
- `FeedController` owns feed preferences and feed-send behavior; `FeedCategoryBookkeeping` isolates category avatar/reference cleanup.
- `FeedSessionCoordinator` connects `FolderSessionStore` to the feed pager: it opens the current folder session, debounces settled-position updates, restores by saved path/index, and provides a synchronous flush for the `ON_STOP` lifecycle callback.

Ports (`ScanPort`, `TransferPort`, `ConfigPort`, `ThumbPort<T>`, `CategorySetsPort` and `AvatarImagePort`) are in the same pure-JVM module. The controllers receive state and effects through constructor arguments; they do not reach into UI screens or app singletons.

## Android boundary and adapters

Android framework values stop at the `:app` boundary:

- `ThumbPort<T>` is bound to `Bitmap` by the app's `ThumbEnginePort` adapter.
- SAF `Uri` values are converted to strings by `SortViewModel`; the app's `CategorySetsStore` converts those strings back to `Uri` for `CategorySets`. Category-set imports run on the controller's IO dispatcher, and `CategorySetStore` caps an imported stream at 1 MiB / 10,000 raw category entries.
- Avatar storage paths and image dimensions are domain values. `AndroidAvatarImageAdapter` performs `ContentResolver` access, bitmap decode/crop and JPEG encoding.
- `MediaScannerConnection`, `TransferService`, app resources (including the localized untitled category name), tree-URI resolution and application-scoped graph construction stay in `:app` wiring.

The following Android integration files remain in `:app` by design: `TransferService`, `StorageVolumes`, `TreeUriResolver`, `CategorySets`, `SystemPlayer`, `AndroidProbes`, `Theme`, `MainActivity`, `SortViewApp` and `AppGraph`. This extraction does not move or re-home them.

## Data persistence and Android backup

`config.json`, `android_prefs.json`, saved category sets and category-avatar images remain included in app backup. `FolderSessionStore` in `:data:store` persists one versioned `AtomicJsonStore` document per canonical volume/folder key under `filesDir/sessions/`, with a 30-folder LRU cap; `FeedSessionCoordinator` updates only the last-viewed path/index, debounced at 500 ms and synchronously flushed on Feed `ON_STOP`. Resume prefers the saved path and falls back to a clamped index. `ReviewedStore` is independent: it keeps `{path, size, mtime}` TSV rows under `filesDir/reviewed/<folderKey>.tsv`, with URL-safe Base64 paths, a 50,000-entry access-ordered cap, 500 ms debounced atomic writes, and lazy fingerprint invalidation when one page is requested on IO. `FeedReviewedCoordinator` opens the set for the selected volume/folder, snapshots paths/count without fingerprint checks, and validates only a marked file when its Feed page settles; `FeedToolsSheet` exposes the display filter and confirmed clear, while the rail's mark action has Snackbar Undo. Pruning missing paths is reserved for completed scans. S11 introduced `UndoJournalStore` for per-entry state and `{size, mtime}` fingerprints, retaining at most 20 rounds within seven days. S12 wires it through `UndoJournalCoordinator` and `TransferJournalPort`: `UndoController` attaches unique entry tickets, and `TransferEngine` dispatches a batch of `PREPARED` entries on IO before any member reaches a worker. S12b replaces hot-path whole-document rewrites with a sequenced append-only `filesDir/undo_journal.jsonl` log and periodic atomic snapshots in `undo_journal.json`. Only the durable pre-destructive checkpoint (`RENAME_PREPARED` for rename or `VERIFIED` for copy) and final `COMMITTED` are per-file synchronous writes; other progress stays in memory. A required checkpoint failure stops before source removal and is surfaced as a localized error; after an irreversible move, the destination is retained and the previous durable checkpoint remains available for future recovery. Startup recovery and crash-recovered Undo validation remain S13 work. `TransferService` implements the Android 15 `dataSync` timeout callback by cancelling the queue at safe boundaries, removing its foreground notification, and stopping the timed-out start. The API 30-and-lower `backup_rules.xml` and API 31+ `data_extraction_rules.xml` explicitly exclude `sessions/`, `reviewed/`, `undo_journal.json`, `undo_journal.jsonl`, and a legacy `filesDir/cache/`. Android omits `Context.cacheDir` from backup by default; API 31+ applies the explicit exclusions to both cloud backup and device transfer. The scan cache is already stored under `noBackupFilesDir`; thumbnail and probe caches use `cacheDir`. `scripts/check-backup-rules.py` guards the supported backup domains and intended policy in CI.

## Tests and CI guards

- Controller JVM tests are under `android/core/controller/src/test`; they exercise controller behavior with fakes and temporary files, without Android framework classes.
- `android/core/scan/src/test/.../FolderScannerTest.kt` covers shallow/recursive listing and invalid roots.
- `ArchitectureBoundariesTest` and `ModuleBoundaryTest` enforce package and module direction. Together they contain 16 architecture checks (14 in `ArchitectureBoundariesTest` plus 2 in `ModuleBoundaryTest`), including the new core/data Android-import boundary and the JVM-only controller-module rule.
- `ModuleBoundaryTest` is part of the existing JVM unit-test job in `.github/workflows/build-apk.yml`; it fails on Android/AndroidX imports or Gradle dependencies under `android/core/**` and `android/data/**`, or if `:core:controller` ceases to be a JVM-only, app-independent module. `scripts/check-module-boundaries.sh` provides the same check for local runs.
- `scripts/check-file-sizes.sh` enforces a 400-line maximum for every Kotlin source. `config/file-size-baseline.txt` has no file exemptions.

CI runs the file-size guard, debug APK build and JVM unit tests (including the module-boundary tests). A change is considered CI-validated when these checks pass; a reviewer score is not an additional release gate. CI validation does not replace the user's real-device acceptance tests.
