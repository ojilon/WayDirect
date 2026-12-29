# Testing & CI

## Run unit tests (local)

```bash
./gradlew :app:compileDebugJavaWithJavac :app:testDebugUnitTest
# offline: add --offline
```

Reports:

```text
app/build/test-results/testDebugUnitTest/
app/build/reports/tests/testDebugUnitTest/index.html
```

## Current tests

| Class | Covers |
|-------|--------|
| `TextSanitizerTest` | Space → underscore |
| `FileMutatorTest` | Create / rename / delete in a temp folder |
| `FileItemTest` | Data class fields |
| `NetworkManagerTest` | Upload token has no spaces |
| `NetworkManagerLoopbackTest` | Coalesced `FOUND`, `MATCHES`, bare `READY`/`DONE`, timeouts |
| `FileNamesTest` | Pure Java file-name / parent-path extraction |
| `FileTypesTest` | Extension → `IMAGE`/`VIDEO`/`TEXT`/`DOCUMENT` classification |
| `ImageSamplingTest` | Power-of-two downsample calculation |

---

## How unit tests are made (learn & add your own)

### 1. Where files live

```text
app/src/main/java/com/waydirect/<package>/Foo.java     ← production code
app/src/test/java/com/waydirect/<package>/FooTest.java ← unit test
```

Mirror the **package** of the class under test. Pure Java helpers in `logic/` and `util/` are the easiest to test.

### 2. Minimal test class

```java
package com.waydirect.util;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class TextSanitizerTest {
    @Test
    public void replacesSpaces() {
        assertEquals("a_b", TextSanitizer.replaceSpacesWithUnderscores("a b"));
    }
}
```

- `@Test` marks a test method.
- `assertEquals` / `assertTrue` / `assertFalse` check results.
- Method names describe the behaviour.

### 3. Arrange → Act → Assert

```java
@Test
public void renameFile() {
    // Arrange
    FileMutator.createFile(tempDir.getAbsolutePath(), "old.txt");

    // Act
    FileMutator.Result result = FileMutator.rename(...);

    // Assert
    assertTrue(result.ok);
}
```

### 4. Temp files (`@Before` / `@After`)

For disk tests, create a temp directory before each test and delete it after (see `FileMutatorTest`).

### 5. What makes a good unit test

- **Fast** — no network, no real device UI.
- **Deterministic** — same result every run.
- **One main behaviour** per test method.
- Prefer testing **pure Java** helpers (`FileNames`, `FileTypes`, `ImageSampling`, `FileMutator`, `TextSanitizer`).

### 6. What not to unit-test here

| Avoid in unit tests | Prefer |
|---------------------|--------|
| JNI / Odin native | Device smoke / later native tests |
| Full Fragment UI clicks | Espresso (`androidTest`) |
| Live WayDirectPC sockets | Manual / loopback integration |

`testOptions.unitTests.returnDefaultValues = true` in `app/build.gradle`; Android `Context`-dependent calls are not exercised in local unit tests.

### 7. Adding a test for a new feature

1. Write or change production code.
2. Add `SomethingTest.java` under `src/test/java/com/waydirect/...`.
3. Run `./gradlew :app:testDebugUnitTest`.
4. Fix code or test until green.

---

## Instrumented tests (optional)

```text
app/src/androidTest/java/...
./gradlew :app:connectedDebugAndroidTest
```

Needs a device/emulator. Dependencies are declared in `app/build.gradle`.

---

## GitHub Actions

`.github/workflows/android-ci.yml` runs unit tests on push/PR.

---

## Python tool hook

```text
./gradlew :app:testDebugUnitTest
# exit code 0 = pass
```

Then continue to `assembleDebug` / `assembleRelease` (see [RELEASE_AND_BUILD.md](RELEASE_AND_BUILD.md)).
