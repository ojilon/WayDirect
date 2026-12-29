# WayDirect — Android end (detailed)

Android app for local file management and transfers with **WayDirectPC** over hotspot.

This document matches the **current** codebase on branch `refactor/improve_duplicates_route`.
For the quick overview, start with [README.md](README.md).

---

## Prerequisites

- Android Studio or command-line Android SDK
- **JDK 21**
- **NDK** `30.0.16248370` (pinned in `app/build.gradle` and `gradle.properties`)
- **Odin** `dev-2026-11` (only when rebuilding `libwaydirect_engine.so`; a prebuilt `.so` is checked in)
- Device or emulator with ABI `arm64-v8a`
- Optional: PC running WayDirectPC for Transfer tests

Min SDK **26** (Odin path needs API 29), target SDK **34**, compile SDK **36**.

---

## Clone & branch

```bash
git clone https://github.com/ojilon/WayDirect.git
cd WayDirect
git checkout refactor/improve_duplicates_route
```

---

## Configure PC address

```text
app/src/main/java/com/waydirect/logic/Config.java
```

```java
public static final String HOST = "192.168.43.41"; // PC hotspot IP
public static final int PORT = 5000;
```

---

## Build & install

```bash
./gradlew :app:testDebugUnitTest     # unit tests
./gradlew :app:assembleDebug         # debug APK
./gradlew :app:assembleRelease       # release (signing optional)

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.waydirect.debug/com.waydirect.android.MainActivity
```

To rebuild native first: `pwsh native/build-android.ps1` (no CMake; `.so` is copied into `app/src/main/jniLibs/arm64-v8a/`).

| Output | Path |
|--------|------|
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Release APK | `app/build/outputs/apk/release/` |

**Version & ABIs** — edit only `gradle.properties` (`app.versionCode=2`, `app.versionName=0.2.0`, `aurora.abiFilters=arm64-v8a`).

Signing: copy `keystore.properties.example` → `keystore.properties` (gitignored), or set `WAYDIRECT_STORE_FILE` / `WAYDIRECT_STORE_PASSWORD` / `WAYDIRECT_STORE_ALIAS` / `WAYDIRECT_KEY_PASSWORD` env vars.
See [docs/RELEASE_AND_BUILD.md](docs/RELEASE_AND_BUILD.md).

---

## App screens

Six destinations in `NavigationBarView` (`activity_main.xml`, `menu_bottom_nav.xml`), switched by `android/MainActivity.switchToScreen(...)`:

### Home
- Recent files grouped by day (native grouped-day JSON) + recent-transfer hint (`HomeLogic`)
- Shortcuts to Files / Transfer / Storage; Terminal shortcut shows a coming-soon toast
- Appearance sidebar (theme + glass blur)

### Files
- Left drawer (Downloads, DCIM, Movies, Documents, …) — paths via `bridge/AppDirs`, decisions in `FilesLogic`
- Remembers its folder + explicit Up button (`screen/BrowseSession`)
- List directory (**Action 3**), live scoped search with previous-list-first (**Action 8**, file-backed, busy retry)
- Long-press item → open / rename / delete; long-press path bar → new file / folder
- Open routes via `FileOpenHelper` + `logic/FileTypes` → Image / Video / Text / Document activity

### Storage
- Shared stats snapshot + category sizes + ring chart (`StorageRingView`) + Refresh (forces recompute)

### Transfer
Sideways tabs (Guide | Transfer | Search | Browse | Network), orchestrated by `TransferLogic`:
- **Guide** — connection steps as a static page
- **Transfer** — `/ask` download, `/upload` search-and-send, session summary
- **Search** — global index search with multi-select send; folders open inline with Up
- **Browse** — save-folder picker with filter + Up (remembers folder)
- **Network** — test connection, listener, session stats, activity log, recents
- Multi-select queue (`modules/transfer/queue.json`) uploads one file per `/upload`;
  upload basenames are space-sanitized for the protocol (local files untouched)

### Cleaner
- Card grid + sideways utility tabs (Utilities | Duplicates | Large files), orchestrated by `CleanerLogic`
- Duplicates: exact groups with keeper suggestion, review-only related groups, move-to-holding
- Large files: top-50 over 10 MB, move-to-holding
- Flat list rows with thin separators and a small visual gap between duplicate groups

### Internals
- Read-only browser of the private app home (`files/WayDirect/`): index, cache,
  `paths.json` manifest, logs. Files open in `TextViewerActivity` / `DocumentActivity` via
  `PreviewLogic` + native preview (**Action 19**, capped, binary refused).

---

## Architecture

```text
XML layouts + ViewBinding
        │ render / wire events
        ▼
screen/  Fragments, viewer Activities, adapters   (thin Android glue)
        │ simple method calls + view-state objects
        ▼
logic/   *Logic.java  (flow, status text, parsing, decisions)
        │ native calls / storage helpers
        ├──────────────► bridge/  NativeEngine, Bridge, PathRegistry, PathCache, FileLeases
        │                        │ paths in, files out, {status,path} back
        │                        ▼
        │               native/  Odin + thin bionic-safe C FFI
        │
        └──────────────► network/ (Java sockets), storage/, transfer/, util/
```

Java sockets (`NetworkManager`) stay on the Java side. `bridge/` is intentionally untouched by screen refactors.

### Native action IDs

| ID | Purpose | Shape |
|----|---------|-------|
| 3 | List directory | path → JSON list |
| 4 | Network info | tiny JSON |
| 5 | Filter documents | path → JSON list |
| 6 | Start listener | port → status |
| 8 | Search files | `root\|out\|query` → `{status,path}` |
| 9 | Find large files | `root\|min\|max\|out` → `{status,path}` |
| 10 | Find duplicates | `root\|out` → `{status,path}` |
| 11 | Plan organize | `root\|out` → `{status,path}` |
| 12 | Apply organize | `plan\|report` → `{status,path}` |
| 13 | Get cached stats | path → `{status,path}` |
| 14 | Init app paths | root → manifest + `all_ready` |
| 15 | Build index | `root\|indexPath` → status |
| 16 | Invalidate cache | path → status |
| 17 | Index meta | index path → `{status,path,bytes,modified_unix}` |
| 18 | Search index | `out\|index\|max\|query` → `{status,path}` |
| 19 | Read text file | `path\|max_bytes` → capped lines (read-only) |
| 21 | Group index by day | `out\|index\|maxDays\|maxPerDay` → `{status,path}` |

Action 7 (inline stats) is deprecated; see `bridge/NativeEngine.java` for the authoritative list and `docs/STORAGE_AND_TRANSFER.md` for callers.

### Main source map

```text
app/src/main/java/com/waydirect/
  android/       MainActivity (single entry point)
  screen/        Home/Files/Storage/Transfer/Cleaner/Internal/Terminal fragments,
                 Document/TextViewer/Image/Video activities, adapters, BrowseSession,
                 FileOpenHelper, FileItem, DaySection, StorageRingView
  logic/         HomeLogic, FilesLogic, StorageLogic, TransferLogic, CleanerLogic,
                 InternalLogic, PreviewLogic, MediaLogic, AppearanceUi, AppPaths,
                 Config, FileNames, FileTypes, ImageSampling, ThemePrefs,
                 GlassBlur, UiChrome
  bridge/        NativeEngine, Bridge, PathRegistry, PathCache, FileLeases,
                 AppDirs, NativeCache, Stats, StatsSnapshot, StorageCapacity, RouteLogger
  network/       NetworkManager, NetworkCallback
  storage/       FileMutator, FileIndexer, FolderSkipController, helpers
  transfer/      TransferController, TransferQueue, RecentTransfersStore, NetworkStatus
  util/          FormatSizes, TextSanitizer

native/
  jni/            waydirect_jni.odin — pure Odin JNI boundary
  odin/           waydirect_core.odin — action router
  core/ storage/ documents/ transfer/ media/ preview/
  file_system_bridge/  android_fs.c + Odin wrappers
```

---

## Transfer protocol (phone ↔ WayDirectPC)

```text
Download:
  phone → /ask <filename>\n
  pc    → FOUND <size>\n + <size> raw bytes
          or MATCHES <n>\n + names, or ERROR <code>\n

Upload:
  phone → /upload <basename>\n   (basename space-sanitized)
  pc    → READY                  (bare token, no trailing newline)
  phone → <raw bytes>
  pc    → DONE\n | ERROR <code>\n
```

Upload basenames are space-sanitized for the protocol token only (`file name` → `file_name`); the local file is never renamed.
Downloads land in the public save folder (default `Download/`); uploads use absolute paths from index search / browse / queue.

---

## Tests & CI

```bash
./gradlew :app:testDebugUnitTest
```

- Unit tests: `TextSanitizer`, `FileMutator`, `FileItem`, `NetworkManager` (+ loopback), `FileNames`, `FileTypes`, `ImageSampling`
- CI: `.github/workflows/android-ci.yml`
- How to write more: [docs/TESTING.md](docs/TESTING.md)

---

## Documentation index

| File | Topic |
|------|-------|
| [docs/APP_MAP.md](docs/APP_MAP.md) | Current package map + where to edit |
| [docs/HOME_AND_FILES.md](docs/HOME_AND_FILES.md) | Home + Files flow |
| [docs/STORAGE_AND_TRANSFER.md](docs/STORAGE_AND_TRANSFER.md) | Storage, Transfer, FileMutator |
| [docs/MEDIA_AND_DOCUMENTS.md](docs/MEDIA_AND_DOCUMENTS.md) | Viewers + preview logic |
| [docs/RELEASE_AND_BUILD.md](docs/RELEASE_AND_BUILD.md) | Version, ABI, signing |
| [docs/TESTING.md](docs/TESTING.md) | Tests |
| [docs/XML_UI_GUIDE.md](docs/XML_UI_GUIDE.md) | Learn / improve XML UI |
| [docs/ICONS.md](docs/ICONS.md) | Vector launcher & nav icons |
| [docs/BRIDGE_PLAN.md](docs/BRIDGE_PLAN.md) | Historical file-backed bridge plan |
| [docs/TRANSFER_CLEANER_PLAN.md](docs/TRANSFER_CLEANER_PLAN.md) | Transfer + Cleaner rework plan |
| [docs/CLEANER_IDEAS.md](docs/CLEANER_IDEAS.md) | Cleaner utility backlog |
| [docs/ADB_GUIDE.md](docs/ADB_GUIDE.md) | Install / logcat / inspect |
| [docs/ROUTE_LOGGING.md](docs/ROUTE_LOGGING.md) | Route logs on device |

---

## Permissions

Declared in `AndroidManifest.xml`:

- `INTERNET`
- `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` (+ `requestLegacyExternalStorage`)
- At runtime `MainActivity` requests **Manage all files access** (`isExternalStorageManager`)
  for full shared-storage browsing on Android 11+.

---

## Troubleshooting

| Issue | What to try |
|-------|-------------|
| Build / NDK fails | Install matching NDK; `./gradlew clean`; check `ndkVersion` |
| App only on your phone | Ensure device ABI is in `aurora.abiFilters` (`arm64-v8a`) |
| Transfer fails | Same hotspot; WayDirectPC running; correct `Config.HOST`/`PORT` |
| Empty file list | Storage permission; path exists (`/storage/emulated/0/...`) |
| Large scan slow | Expected on full tree; threshold is 10 MB in the Cleaner tab |
| Release unsigned | Add `keystore.properties` or `WAYDIRECT_*` env vars |

---

## Status notes

- **Usable** for browse, search, local file ops, storage overview, PC transfer
  queue, duplicates + large-file cleanup (with move-to-holding)
- **Document rendering**: text preview via `PreviewLogic` + native **Action 19**;
  rich formats (PDF/office) wait on engines under `native/third_party/`
- Cleaner Java-side duplicates/large-files route is documented for later native migration
  (`// TODO: candidate for native/`); see `CleanerLogic` and `docs/APP_MAP.md`
