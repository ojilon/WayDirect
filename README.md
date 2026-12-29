# WayDirect (Android) — Odin native + Material 3 Java/XML

Android client for browsing local storage and transferring files with a PC companion over a phone hotspot.

**Current branch:** `refactor/improve_duplicates_route`

- **UI:** Material 3 Java + XML (ViewBinding, `NavigationBarView`, Fragments)
- **Logic layer:** `logic/*Logic.java` owns screen flow, parsing, status text and decisions; `screen/*Fragment.java` is thin Android glue
- **Native engine:** Odin (`native/**/*.odin`) + thin bionic-safe C FFI
- **JNI:** pure Odin (`native/jni/waydirect_jni.odin`) using official Android bindings
- **Build:** `native/build-android.ps1` produces `libwaydirect_engine.so`; Gradle packages Java/resources + the pre-built `.so`
- **Target:** `minSdk` 26 (Odin path needs API 29), `targetSdk` 34, `compileSdk` 36, Java 21, ABI `arm64-v8a` only

| Doc | Purpose |
|-----|---------|
| [docs/APP_MAP.md](docs/APP_MAP.md) | Current package layout, screen → Java/Logic/layout map, coding habits |
| [docs/XML_UI_GUIDE.md](docs/XML_UI_GUIDE.md) | Layouts, tokens, flat list rows, Cleaner group separation |
| [docs/HOME_AND_FILES.md](docs/HOME_AND_FILES.md) | Home + Files flow |
| [docs/STORAGE_AND_TRANSFER.md](docs/STORAGE_AND_TRANSFER.md) | Storage, Transfer, `FileMutator`, action IDs |
| [docs/MEDIA_AND_DOCUMENTS.md](docs/MEDIA_AND_DOCUMENTS.md) | Viewer routing, preview logic |
| [docs/TESTING.md](docs/TESTING.md) | Unit tests and CI |
| [docs/ADB_GUIDE.md](docs/ADB_GUIDE.md) | Install, logcat, inspect private files |
| [docs/RELEASE_AND_BUILD.md](docs/RELEASE_AND_BUILD.md) | Version, ABI, signing |
| [README_ANDROID_END.md](README_ANDROID_END.md) | Broader Android setup / structure notes |
| [native/MODULES.md](native/MODULES.md) | Native modular layout + dependency graph |
| [JOURNEY_ODIN_ANDROID_BINDINGS.md](JOURNEY_ODIN_ANDROID_BINDINGS.md) | How official Odin Android bindings were adopted |
| [NEXT_STEPS_ODIN_BINDINGS.md](NEXT_STEPS_ODIN_BINDINGS.md) | Odin packaging notes and remaining native work |

---

## Quick start

```bash
# Odin on PATH (dev-2026-11 or compatible): https://odin-lang.org/docs/install/
odin version

# 1) Native shared library (Windows host with Odin + NDK)
pwsh native/build-android.ps1
# → native/build/arm64-v8a/libwaydirect_engine.so
# → copied into app/src/main/jniLibs/arm64-v8a/

# 2) APK + unit tests (pre-built .so already checked in for quick iteration)
./gradlew :app:compileDebugJavaWithJavac :app:testDebugUnitTest
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

Set the PC address in `app/src/main/java/com/waydirect/logic/Config.java` (`HOST` / `PORT`) before Transfer tests.

Install / launch:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.waydirect.debug/com.waydirect.android.MainActivity
adb logcat -s WayDirectNative WayDirectBridge WayDirectLog AndroidRuntime
```

---

## What the app does

| Tab | Role |
|-----|------|
| **Home** | Recent files grouped by day, recent-transfer hint, shortcuts |
| **Files** | Browse, scoped search, create/rename/delete, open image/video/document |
| **Storage** | Stats snapshot, category sizes, ring chart, refresh |
| **Transfer** | Connection, download/upload, index search, browse-for-save, multi-send queue, recent history |
| **Cleaner** | Duplicates (keeper suggestion + review-only related groups), large files, move-to-holding |
| **Internals** | Read-only view of private app home (index, cache, logs, manifest) |

**Architecture**

- `android/` — `MainActivity`, the single entry point (native init, storage permission, bottom navigation)
- `screen/` — thin Fragments, viewer Activities, adapters and ViewBinding glue
- `logic/` — one `*Logic` companion per screen plus shared pure helpers (`FileNames`, `FileTypes`, `ImageSampling`, `AppearanceUi`, `Config`, …)
- `bridge/` — untouched doorway to native: action IDs, path registry, leases, result-path cache
- `network/` — Java sockets to PC (`NetworkManager`)
- `storage/`, `transfer/`, `util/` — file mutator, queue/recent store, formatting helpers

Large native results are file-backed: native writes under the private app home and returns a small `{status, path}` reply. There is **no** C/C++ under `app/`. All native sources live under `native/`.

---

## Project layout

```text
WayDirect/
├── app/                         # Android application (Java + XML only)
│   └── src/main/
│       ├── java/com/waydirect/
│       │   ├── android/         # MainActivity (entry point)
│       │   ├── screen/          # Fragments, viewer Activities, adapters, helpers
│       │   ├── logic/           # Screen logic classes + shared helpers
│       │   ├── bridge/          # NativeEngine, Bridge, PathRegistry, leases, caches
│       │   ├── network/         # Hotspot protocol to PC
│       │   ├── storage/         # FileMutator, FileIndexer, helpers
│       │   ├── transfer/        # TransferController, queue, recent store
│       │   └── util/            # FormatSizes, TextSanitizer
│       ├── res/                 # Layouts, drawables, themes, menus
│       └── jniLibs/arm64-v8a/   # Pre-built libwaydirect_engine.so (from build-android.ps1)
├── native/                      # Odin + thin C FFI (the engine)
│   ├── build-android.ps1        # Builds the .so (Odin + NDK clang for C)
│   ├── MODULES.md
│   ├── jni/waydirect_jni.odin   # JNI_OnLoad + Java_* exports
│   ├── odin/waydirect_core.odin # Action router + C ABI exports
│   ├── core/ storage/ documents/ transfer/ media/ preview/
│   └── file_system_bridge/      # android_fs.c + Odin wrappers
├── docs/
├── JOURNEY_ODIN_ANDROID_BINDINGS.md
├── NEXT_STEPS_ODIN_BINDINGS.md
├── gradle.properties            # versionCode, versionName, aurora.abiFilters=arm64-v8a
└── .github/workflows/android-ci.yml
```

---

## Native build notes

- **No CMake / no `externalNativeBuild` in Gradle.** The `.so` is produced by `native/build-android.ps1` and dropped into `jniLibs`.
- Odin owns the router and domain logic. Remaining **C** files are intentional bionic-safe wrappers (`opendir` / `readdir` / `stat` / `open` / `read` — no `statx` / `openat2` on API 29 seccomp).
- Large results never cross JNI as big strings; native writes under the app cache and returns `{status, path}`.

See [native/MODULES.md](native/MODULES.md) and [NEXT_STEPS_ODIN_BINDINGS.md](NEXT_STEPS_ODIN_BINDINGS.md) (including why `odin bundle android` does not replace Gradle for this Material 3 UI).

---

## Build / release reference

| Topic | Where |
|-------|-------|
| Version / ABI / signing | `gradle.properties`, `app/build.gradle`, [docs/RELEASE_AND_BUILD.md](docs/RELEASE_AND_BUILD.md) |
| Unit tests | [docs/TESTING.md](docs/TESTING.md) |
| adb / logcat | [docs/ADB_GUIDE.md](docs/ADB_GUIDE.md) |
| UI tokens / XML | [docs/XML_UI_GUIDE.md](docs/XML_UI_GUIDE.md), [docs/FRONTEND_IMPROVEMENTS.md](docs/FRONTEND_IMPROVEMENTS.md) |

Default ABI (`aurora.abiFilters` in `gradle.properties`): `arm64-v8a`.

---

## Related

- PC companion work lives in related repos/branches as you maintain them
- Odin docs: [odin-lang.org/docs](https://odin-lang.org/docs/)
