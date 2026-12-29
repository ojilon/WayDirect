# ADB guide: install, logcat, inspect (WayDirect)

All commands run from the repo root on your PC. `adb` lives at
`<sdk>/platform-tools/adb` — replace `<sdk>` with your Android SDK path
(or put `platform-tools` on `PATH` and call `adb` directly).

```powershell
$ADB = "<sdk>/platform-tools/adb.exe"
```

Phone prep (once): Settings → Developer options → enable **USB debugging**
(plug in, accept the RSA fingerprint prompt on the phone when asked).

---

## 1. Is the phone visible?

```powershell
& $ADB devices
```

You want your serial plus the word `device`. `unauthorized` means: accept the
prompt on the phone screen, then run it again.

## 2. Build + install the debug APK

```powershell
.\gradlew.bat :app:assembleDebug
& $ADB install -r app/build/outputs/apk/debug/app-debug.apk
```

- `-r` reinstalls over the existing copy. Expect `Success`.
- Debug package is `com.waydirect.debug` (see `applicationIdSuffix ".debug"` in
  `app/build.gradle`), so it never touches a release install.
- First install (no existing app): drop `-r`.

## 3. Launch from the terminal (optional)

```powershell
& $ADB shell am start -n com.waydirect.debug/com.waydirect.android.MainActivity
```

## 4. Watch logs while you tap around

```powershell
& $ADB logcat -c   # clear old noise first
& $ADB logcat | Select-String "WayDirectNative|WayDirectBridge|WayDirectLog|AndroidRuntime"
```

- `WayDirectNative` — `initAppPaths` prints the resolved private app root.
  If you see `paths_not_initialized`, init never ran.
- `WayDirectBridge` — action id, duration, lease and reply size (logcat only).
- `WayDirectLog` — per-route plain-text logs (mirrored to `files/WayDirect/logs/<route>/`).
- `AndroidRuntime` — crashes. Copy the whole `FATAL EXCEPTION` block (it names
  file/line) and fix it rather than guessing.
- Everything else (`BufferQueueProducer`, `GC freed ...`) is normal system noise.

## 5. Inspect the private app home (no root needed)

Internal files live under `getFilesDir()` and are invisible to file
explorers — but `run-as` lets you look inside a debuggable build:

```powershell
& $ADB shell run-as com.waydirect.debug ls -R files/WayDirect
& $ADB shell run-as com.waydirect.debug cat files/WayDirect/paths.json
& $ADB shell run-as com.waydirect.debug cat files/WayDirect/logs/cleaner/$(Get-Date -Format yyyy-MM-dd).log
```

The **Internals** tab also shows this read-only browser on device.

## 6. Uninstall / start clean

```powershell
& $ADB uninstall com.waydirect.debug
```

Useful to test first-run init from scratch. If an install fails with signature
mismatch, uninstall first, then install.

## 7. Signed vs unsigned APKs

- **Debug** (`assembleDebug`): automatically signed with a dev key.
- **Unsigned release**: Android refuses to install it
  (`INSTALL_PARSE_FAILED_NO_CERTIFICATES`). A release must be signed.
- **Signed release**: create `app/keystore.properties` from
  `keystore.properties.example`, then:

```powershell
.\gradlew.bat :app:assembleRelease
& $ADB install app/build/outputs/apk/release/app-release.apk
```

Verify any APK's signature with:

```powershell
& "<sdk>/build-tools/<version>/apksigner.bat" verify --print-certs app/build/outputs/apk/<variant>/app-<variant>.apk
```

## 8. Typical loop

```powershell
.\gradlew.bat :app:assembleDebug
& $ADB install -r app/build/outputs/apk/debug/app-debug.apk
& $ADB logcat -c
& $ADB logcat | Select-String "WayDirectNative|WayDirectBridge|WayDirectLog|AndroidRuntime"
# tap around on the phone, read the filtered output
```

### Useful variants

**Only your app's process, errors and above:**

```bash
adb logcat --pid=$(adb shell pidof -s com.waydirect.debug) *:E
```

**All levels for your app only:**

```bash
adb logcat --pid=$(adb shell pidof -s com.waydirect.debug)
```

**Start app then attach:**

```bash
adb logcat -c && adb shell am start -n com.waydirect.debug/com.waydirect.android.MainActivity && adb logcat --pid=$(adb shell pidof -s com.waydirect.debug) *:E
```

**Tag-based filter:**

```bash
adb logcat WayDirectNative:E WayDirectBridge:E WayDirectLog:E AndroidRuntime:E *:S
```

`*:S` silences everything else. Use package `com.waydirect` (no `.debug`) for release builds.
