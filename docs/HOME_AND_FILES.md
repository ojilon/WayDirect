# Home & Files — how it works

This document explains the current architecture of the **Home** and **Files** screens so you can learn how the pieces connect.

---

## Big picture

```text
android/MainActivity  (single entry point: native init, permission, bottom nav)
        │  switchToScreen(String)
        ├── screen/HomeFragment   → logic/HomeLogic
        ├── screen/FilesFragment  → logic/FilesLogic
        ├── screen/StorageFragment → logic/StorageLogic
        └── …
```

**Rule:** `screen/` holds Android glue (lifecycle, ViewBinding, adapters, dialogs, rendering); `logic/` owns flow, status text and decisions; `bridge/` is the untouched doorway to native. JNI carries small `{status, path}` replies, never bulk data.

---

## Home screen

### Files involved

| File | Role |
|------|------|
| `res/layout/fragment_home.xml` | Recent-by-day list, shortcut buttons, options sidebar |
| `screen/HomeFragment.java` | Inflates layout, wires shortcuts and sidebar, renders `DaysResult` |
| `logic/HomeLogic.java` | Builds index, groups by day, parses JSON, shortcut/appearance decisions |
| `screen/DaySectionAdapter.java` + `DaySection.java` | Day sections with up to 4 preview thumbnails |

### Flow

1. `HomeFragment.onCreateView` creates `HomeLogic`, wires shortcuts/sidebar and calls `logic.loadDays(...)`.
2. `HomeLogic.loadDays` shows `"Indexing files…"`, runs `NativeEngine.buildIndexAsync` (Action 15), then `groupIndexByDayAsync` (Action 21, 14 days / 50 per day).
3. It reads the grouped JSON via `PathCache` / `NativeCache`, parses `days[]` → `DaySection` objects and computes the status (`"N day(s)"`, `"No recent files"`, `"No day data yet"`).
4. `HomeFragment` submits the sections to `DaySectionAdapter` and sets `homeDaysStatus`.
5. `logic.recentTransferHint(context)` fills `recentTransfersEmpty` (refreshed in `onResume`).

### Quick actions

`HomeLogic.onShortcut(id)` returns a `ShortcutAction` (screen name or message). `HomeFragment` calls `MainActivity.switchToScreen(name)` or shows the toast — no duplicated navigation logic.

---

## Files screen

### Files involved

| File | Role |
|------|------|
| `res/layout/fragment_files.xml` | DrawerLayout + search bar + path bar + RecyclerView + empty state |
| `res/menu/nav_menu.xml` | Left drawer items |
| `res/layout/item_file.xml` | Flat list row with 1dp separator |
| `screen/FileItem.java` | Public final row data (`name`, `path`, `details`, `directory`, `sizeBytes`) |
| `screen/FileAdapter.java` | RecyclerView adapter (selection mode lives here) |
| `screen/FilesFragment.java` | ViewBinding, dialogs, drawer and rendering from `ViewState` |
| `logic/FilesLogic.java` | Directory listing, search, mutations, dialog text, drawer decisions |

### Flow — browsing

1. `FilesLogic.onScreenShown` restores last folder from `BrowseSession.filesCurrentPath` or uses `AppDirs.externalRoot()`.
2. `logic.loadDirectory` persists the path, sends **Action 3** (`NativeEngine.processActionAsync`) and emits a `ViewState` loading update, then a `ViewState` with parsed `FileItem` rows.
3. `FilesLogic.onRowClick` chooses browse vs open; `FileOpenHelper` + `logic/FileTypes` picks the viewer Activity.
4. `logic.goUp` navigates to the parent or emits `"Already at the top"`.

### Flow — side drawer

`FilesLogic.onDrawerItemSelected(menuId)` maps `R.id.nav_*` to destination paths (Downloads, DCIM, Movies, Documents, refresh), a theme cycle (`AppearanceUi`) or `"External / SD – coming soon"`. The Fragment only checks the theme menu title and renders the returned `ViewState`.

### Flow — search

- User presses search; `FilesLogic.onSearchSubmitted` trims the query and calls `search`.
- `PathCache.remember("search", out)` moves the previous result path to `previous`; cached items are shown immediately under `"Searching…"`.
- `NativeEngine.searchFilesAsync` (Action 8) writes exact/related matches to `out`; a `"busy"` reply retries once after 400 ms (stale queries ignored).
- Result header becomes `Results for "<query>"` / `No results for "<query>"`.

### Flow — create / rename / delete

Dialogs stay in `FilesFragment`; option labels, hints, prompt text and post-mutation reload flow live in `FilesLogic` (`createEntry`, `rename`, `delete` call `FileMutator` and reload the current directory on success, invalidating the stats snapshot on delete).

---

## Document viewer

Tapping a file calls `FileOpenHelper.open(context, path)`:

1. `logic/FileTypes.kindOf(path)` classifies by extension → `ImageActivity`, `VideoActivity`, `TextViewerActivity` or `DocumentActivity`.
2. `logic/PreviewLogic.load(...)` calls native **Action 19** (capped lines, binary refused), parses JSON and returns display text + route log info.

See [MEDIA_AND_DOCUMENTS.md](MEDIA_AND_DOCUMENTS.md).

---

## Design system (central)

- `res/values/colors.xml` → dark (default)
- `res/values-night/colors.xml` → light
- `res/values/themes.xml` wires those colours into Material 3 roles.
- Flat rows (`item_file.xml`), thin separators, square Cleaner controls — see [XML_UI_GUIDE.md](XML_UI_GUIDE.md).

---

## Action IDs currently used

| ID | Purpose | Called from |
|----|---------|-------------|
| 3 | List directory | `logic/FilesLogic` |
| 8 | Scoped search → result file | `logic/FilesLogic` |
| 15, 17, 18, 21 | Index build / meta / search / group-by-day | `logic/HomeLogic`, `logic/TransferLogic` |
| 19 | Capped text preview | `logic/PreviewLogic` |
| 13 | Cached stats snapshot | `bridge/Stats` (`logic/StorageLogic`) |

Full table lives in `bridge/NativeEngine.java`.

---

## What you should remember

- **Fragments own their layout; logic owns the flow.** `MainActivity` only switches fragments.
- **Never put business logic in the Activity or XML.**
- Prefer **files over JNI strings**: native writes results, Java reads them.
- Leave `// TODO: candidate for native/` on remaining heavy Java work.
