# App map — where to change things

Short guide so Java, logic and XML stay easy to update. Prefer **small edits** in the file named below; avoid cross-package rewrites unless the map says so.

Related: [XML_UI_GUIDE.md](XML_UI_GUIDE.md) (layouts/tokens), [ROUTE_LOGGING.md](ROUTE_LOGGING.md) (logs), [README.md](../README.md) (overview).

---

## Packages under `app/src/main/java/com/waydirect/`

| Package | Owns | Edit when… |
|---------|------|------------|
| **`android/`** | `MainActivity` (single entry point: native init, permissions, bottom navigation) | App startup, screen switching, storage permission |
| **`screen/`** | Fragments, viewer Activities, adapters, `FileOpenHelper`, `BrowseSession`, `FileItem`, `DaySection`, `StorageRingView` | Lifecycle, ViewBinding, adapter/dialog/UI glue only |
| **`logic/`** | One `*Logic` companion per screen + shared helpers | Screen behaviour, status text, parsing, decisions, formatting |
| **`bridge/`** | Doorway to native (`NativeEngine`, `Bridge`, `PathCache`, `PathRegistry`, leases, `RouteLogger`, `Stats`, `AppDirs`) | How Java talks to Odin / log paths — **keep untouched in UI refactors** |
| **`storage/`** | `FileMutator`, `FileIndexer`, `FolderSkipController`, organize helpers | Create/rename/delete, index roots |
| **`transfer/`** | `TransferController`, `TransferQueue`, `RecentTransfersStore`, `NetworkStatus` | Multi-send queue on disk, recent transfers, listener status |
| **`network/`** | `NetworkManager`, `NetworkCallback` | Hotspot upload/download protocol |
| **`util/`** | Pure helpers (`FormatSizes`, `TextSanitizer`) | Formatting used by more than one screen |

**Rule of thumb:** a screen is split in two: `screen/*Fragment.java` creates its `*Logic` instance, wires events to simple logic calls and renders returned view-state objects; `*Logic.java` owns the flow and status text. Screens do **not** open app-private files with raw `File` IO — use `PathRegistry` / `PathCache` / `AppDirs`.

Shared pure helpers in `logic/`: `FileNames` (file/parent names), `FileTypes` (extension → viewer kind), `ImageSampling` (downsample factor), `AppearanceUi` (theme/blur state), `AppPaths` (native app root), `Config` (`HOST` / `PORT`).

---

## Screens → files

| Tab / screen | Fragment / Activity | Logic | Layout |
|--------------|---------------------|-------|--------|
| Home | `screen/HomeFragment.java` | `logic/HomeLogic.java` | `res/layout/fragment_home.xml` |
| Files | `screen/FilesFragment.java` | `logic/FilesLogic.java` | `res/layout/fragment_files.xml` |
| Storage | `screen/StorageFragment.java` | `logic/StorageLogic.java` | `res/layout/fragment_storage.xml` |
| Transfer | `screen/TransferFragment.java` | `logic/TransferLogic.java` | `res/layout/fragment_transfer.xml` |
| Cleaner | `screen/CleanerFragment.java` | `logic/CleanerLogic.java` | `res/layout/fragment_cleaner.xml` |
| Internals | `screen/InternalFragment.java` | `logic/InternalLogic.java` | `res/layout/fragment_internal.xml` |
| Terminal | `screen/TerminalFragment.java` | — (placeholder) | `res/layout/fragment_terminal.xml` |
| List row | `screen/FileAdapter.java` + `screen/FileItem.java` | — | `res/layout/item_file.xml` |
| Text / image / video / doc | `screen/TextViewerActivity.java`, `ImageActivity.java`, `VideoActivity.java`, `DocumentActivity.java` + `FileOpenHelper.java` | `logic/PreviewLogic.java`, `logic/MediaLogic.java`, `logic/FileTypes.java` | `activity_*.xml` |

Shared browse path across tabs: `screen/BrowseSession.java` (static fields only).

---

## OOP habits in this app

1. **`FileItem`** — public final fields (`name`, `path`, `details`, `directory`, `sizeBytes`). No getters. Treat as immutable row data.
2. **Fragments** — inflate ViewBinding in `onCreateView`, null `binding` in `onDestroyView`; keep `onCreateView` short and put setup in clearly named private methods.
3. **`*Logic` classes** — prefer linear, top-to-bottom methods returning small view-state/result objects (`ScanResult`, `ViewState`, `AppearanceUi.State`). Callbacks are delivered on the main thread.
4. **Adapters** — `FileAdapter` owns selection mode and binds `item_file.xml`; fragments pass click listeners, not business rules, into the adapter. `CleanerFragment` adds `DuplicateGroupDecoration` for the visual gap between duplicate groups.
5. **Native results** — async callbacks; always guard `if (binding == null) return;` and prefer `RouteLogger.step(ctx, route, step, detail)` on real user/native actions.
6. **Sizes** — `FormatSizes.of(bytes)` from `util/`; do not copy local `formatSize` helpers into new screens.
7. **Heavy Java work** — leave `// TODO: candidate for native/` on remaining file walking / heavy parsing that could move into `native/`.

---

## XML tokens (change once)

| File | Change for |
|------|------------|
| `res/values/dimens.xml` | Spacing, radii, `divider_thickness`, `button_min_height` (48dp), `list_item_height` (56dp) |
| `res/values/themes.xml` | `Widget.WayDirect.Button*`, `Card`, `BottomNavigation` styles |
| `res/values/colors.xml` (+ night) | Palette |
| `res/values/strings.xml` | User-visible text (avoid literals in XML) |

Flat UI convention: straight edges (`app:cornerRadius="0dp"`) on list rows, tabs and cleaner tiles; `@dimen/divider_thickness` lines between items; `@dimen/spacing_md` screen padding.

---

## Logging

- Java: `RouteLogger` → `files/WayDirect/logs/<route>/YYYY-MM-DD.log`
- Routes: `"home"`, `"files"`, `"transfer"`, `"cleaner"`, `"storage"`, `"preview"`, `"bridge"`, …
- Native: Odin router / C FFI under `native/` (do not edit as part of Java-side refactors)

---

## What not to do in drive-by edits

- Do not reintroduce `core/`, `ui/` or `utils/` packages.
- Do not reintroduce getters on `FileItem`.
- Do not put JSON parsing or screen flow into Fragments or adapters — keep it in `logic/`.
- Do not add logic under `app/src/main/cpp/` — native lives in `native/`.
- Prefer one focused commit per concern (one screen, one doc group, one UI polish).
