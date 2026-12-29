# Media & document viewers

How opening a file chooses a full-window Activity, and where the shared logic lives.

---

## Open path

```text
FilesAdapter / CleanerFragment / HomeFragment (tap file)
    → screen/FileOpenHelper.open(context, path)
        → logic/FileTypes.kindOf(path)
            → IMAGE    → ImageActivity
            → VIDEO    → VideoActivity
            → TEXT     → TextViewerActivity
            → DOCUMENT → DocumentActivity
```

`FileOpenHelper` is the single entry point — do not scatter extension checks. Text-like types use `TextViewerActivity` (native-capped read); unknown types fall through to `DocumentActivity`.

---

## Shared logic

| Helper | Role |
|--------|------|
| `logic/FileTypes.java` | Pure Java extension → `Kind` classification (unit-tested) |
| `logic/PreviewLogic.java` | `"Reading…"`, missing-path toasts, `NativeEngine.readTextFileAsync` (Action 19), JSON parsing (lines/text, binary, truncated, pretty JSON), route logging |
| `logic/MediaLogic.java` | Image/video status text, `ImageSampling.sampleSize` (max side 2048dp), existence checks |
| `logic/ImageSampling.java` | Pure Java power-of-two downsample calculation (unit-tested) |
| `logic/FileNames.java` | Pure Java file-name / parent-path extraction (unit-tested) |

---

## ImageActivity

| Piece | Role |
|-------|------|
| `res/layout/activity_image.xml` | Toolbar, path, ImageView, placeholder |
| `screen/ImageActivity.java` | Downsamples with `BitmapFactory` using `MediaLogic.imageSampleSize` |

Works offline for common still formats. `// TODO: candidate for native/` marks the decode/downsample path for a possible future C++ decoder.

---

## VideoActivity

| Piece | Role |
|-------|------|
| `res/layout/activity_video.xml` | Toolbar, path, VideoView, placeholder |
| `screen/VideoActivity.java` | `VideoView` + `MediaController`, plays local URI |

Device codecs decide what plays. Advanced decoding can move to native under `native/third_party` later.

---

## TextViewerActivity & DocumentActivity

| Piece | Role |
|-------|------|
| `res/layout/activity_text_viewer.xml`, `activity_document.xml` | Toolbar, path, scrollable content |
| `screen/TextViewerActivity.java`, `DocumentActivity.java` | Thin Activities: bind views, show loading text, set `PreviewLogic` result |
| `logic/PreviewLogic.java` | Native read (256 KB for text viewer, 64 KB for document viewer), parse, format, log |
| `native/preview/` | Read-only capped text reader (binary refused) |

Both Activities call `PreviewLogic.load(...)` and only render `preview.text`. Rich formats wait on native/third_party engines.

---

## Manifest

All four viewer Activities are registered with `exported="false"` and theme `Theme.WayDirect`.

---

## Learning points

1. One helper (`FileOpenHelper`) + one pure classifier (`FileTypes`) decide the viewer.
2. Viewers are full Activities so they take over the whole window (as designed).
3. Image/video decoding in Java for now; text preview via native Action 19.
4. Install heavy third_party libs only under `native/third_party/` (gitignored binaries).
