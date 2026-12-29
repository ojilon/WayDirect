# Build, version, ABI & signing

Guide for you and for a Python automation tool that bumps versions, runs tests, and produces debug/release APKs.

---

## 1. Version numbers (`gradle.properties`)

Only these two keys need to change for a release:

```properties
app.versionCode=2
app.versionName=0.2.0
```

| Key | Rule |
|-----|------|
| `app.versionCode` | Integer. **Must increase** every time you install over an older APK. |
| `app.versionName` | Human-readable version users see. |

`app/build.gradle` reads them with `project.property("app.versionCode").toInteger()` and `project.property("app.versionName")`.

**Python tool:** open `gradle.properties`, regex-replace those two lines, save.

---

## 2. CPU architectures (ABI)

```properties
aurora.abiFilters=arm64-v8a
```

The Odin build currently ships `arm64-v8a` only; the pre-built `.so` lives at
`app/src/main/jniLibs/arm64-v8a/libwaydirect_engine.so` (produced by `pwsh native/build-android.ps1`).

**No CMake / no `externalNativeBuild` in Gradle.** Changing ABIs requires a matching target
block in `native/build-android.ps1` plus a rebuilt `.so`.

---

## 3. Gradle commands (tool checklist)

From the **repo root** (where `gradlew` lives):

| Goal | Command |
|------|---------|
| Compile + unit tests | `./gradlew :app:compileDebugJavaWithJavac :app:testDebugUnitTest` |
| Offline variant | `./gradlew.bat compileDebugJavaWithJavac testDebugUnitTest --offline` |
| Debug APK | `./gradlew :app:assembleDebug` |
| Release APK | `./gradlew :app:assembleRelease` |
| Clean | `./gradlew clean` |
| Install debug (USB) | `./gradlew :app:installDebug` |

### Output paths

```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk            # signed if keystore configured
app/build/outputs/apk/release/app-release-unsigned.apk   # if no signing config
```

Debug builds get `applicationIdSuffix ".debug"` (`com.waydirect.debug`) and version suffix `-debug` so they can sit next to a release install.

---

## 4. Signing a release APK

### One-time: create a keystore

```bash
keytool -genkey -v -keystore waydirect-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias waydirect
```

### Configure (local)

```bash
cp keystore.properties.example keystore.properties
# edit passwords + path to .jks
```

`keystore.properties` and `*.jks` are **gitignored**.

### Or use environment variables (CI / Python)

```text
WAYDIRECT_STORE_FILE=/absolute/path/waydirect-release.jks
WAYDIRECT_STORE_PASSWORD=...
WAYDIRECT_KEY_ALIAS=waydirect
WAYDIRECT_KEY_PASSWORD=...
```

Then:

```bash
./gradlew :app:assembleRelease
```

If neither file nor env is set, release still builds but is **unsigned** (fine for local experiments, not for distribution).

---

## 5. Suggested Python pipeline

```text
1. Set app.versionCode / app.versionName in gradle.properties
2. ./gradlew :app:testDebugUnitTest
3. if fail → stop
4. ./gradlew :app:assembleDebug          # optional smoke install
5. Ensure keystore.properties or WAYDIRECT_* env is set
6. ./gradlew :app:assembleRelease
7. Copy APK from app/build/outputs/apk/release/
8. Optional: adb install -r <apk>
```

---

## 6. Notes

- **Never commit** `keystore.properties` or `.jks` files.
- Bump `versionCode` every public APK.
- Native `.so` is produced outside Gradle; Gradle only packages `jniLibs`.
- Later: Play App Bundle (`bundleRelease`) can split ABIs per device — not required for sideload.
