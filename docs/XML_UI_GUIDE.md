# Learning XML UI in WayDirect — current state

How layouts in this project are structured after the Material 3 + flat-list passes, so you can improve them confidently.

---

## 1. Mental model

```text
Activity / Fragment (screen/)  →  inflates  →  XML layout
                                      ↓
                            ViewBinding (binding.buttonX)
                                      ↓
                  logic/*Logic supplies state; screen renders it
```

- **XML** = structure + spacing + colours (looks)
- **`screen/`** = lifecycle, ViewBinding, adapters, dialogs and view updates
- **`logic/`** = behaviour, status text and decisions

Do not put business logic in XML or in Fragments.

---

## 2. Design tokens (change once, app updates)

| File | Holds | Notes |
|------|-------|-------|
| `res/values/colors.xml` | Dark theme colours (`waydirect_*`) | Solid surfaces (`#151A22`); dividers `waydirect_outline_variant`; glass only for blur mode |
| `res/values-night/colors.xml` | Light theme overrides | Same token names, lighter values |
| `res/values/dimens.xml` | Spacing, radii, component dims | `spacing_xs` 4dp … `spacing_xl` 28dp; `radius_xs` 4dp … `radius_xl` 16dp; `divider_thickness` 1dp; `list_item_height` 56dp; `button_min_height` 48dp |
| `res/values/themes.xml` | Material 3 theme wiring | `Widget.WayDirect.Button*`, `Widget.WayDirect.Card`, `BottomNavigation` indicator |
| `res/values/strings.xml` | Every UI string (no literals in layouts) | Status text returned by logic is formatted in Java |

Prefer `@color/waydirect_text_primary` over hard-coded `#FFFFFF` and `@dimen/spacing_md` over `16dp`.

---

## 3. Building blocks we use

### LinearLayout / FrameLayout / ScrollView

Simple stacks, overlays and scrollable content. Put **one** child inside a `ScrollView` (usually a `LinearLayout`).

### Flat list row (`item_file.xml`)

List rows are **not cards or buttons**: a flat `LinearLayout` root with `?attr/selectableItemBackground`, ≥56dp touch target, and a 1dp `waydirect_outline_variant` separator at the bottom.

```xml
<LinearLayout ... android:background="?attr/selectableItemBackground">
  <LinearLayout ... android:minHeight="@dimen/list_item_height"> ... </LinearLayout>
  <View android:layout_height="@dimen/divider_thickness"
        android:background="@color/waydirect_outline_variant" />
</LinearLayout>
```

`FileAdapter` binds `file_icon`, `file_name`, `file_details`, `row_checkbox`. Keep those IDs stable.

### MaterialCardView — utility tiles only

Used for the Cleaner 2-column utility grid (`item_cleaner_card.xml`): `cardCornerRadius="0dp"`, `cardElevation="0dp"`, `1dp` `outline_variant` stroke. Cards are square via `app:layout_constraintDimensionRatio="1:1"`.

### NavigationBarView (Material 3)

Bottom navigation with 6 destinations (`activity_main.xml`, `menu_bottom_nav.xml`), no custom horizontal scroll:

```xml
<com.google.android.material.navigation.NavigationBarView
    android:id="@+id/bottom_navigation"
    app:menu="@menu/menu_bottom_nav"
    app:labelVisibilityMode="labeled"
    app:itemActiveIndicatorStyle="@style/Widget.WayDirect.BottomNavIndicator" />
```

Java: `MainActivity.wireBottomNavigation()` uses `addOnButtonCheckedListener(...)` → `switchToScreen(name)`.

### RecyclerView

Lists (Files, Cleaner duplicates/large files, Transfer tabs, Home day sections) with `FileAdapter`, `DaySectionAdapter` or `CleanerCardAdapter`. In Cleaner, `DuplicateGroupDecoration` adds a small gap + thin rule before each new duplicate group (identified by CleanerLogic's `"KEEP? "` keeper label).

### MaterialButton / TextInputLayout / FloatingActionButton

Cleaner tabs, scan buttons and sidebar buttons use `Widget.WayDirect.Button*` with `app:cornerRadius="0dp"` — straight edges, min 48dp height.

```xml
<com.google.android.material.button.MaterialButton
    style="@style/Widget.WayDirect.Button.Outlined"
    app:cornerRadius="0dp"
    android:minHeight="@dimen/button_min_height"
    android:text="@string/btn_scan_large" />
```

---

## 4. Spacing rules of thumb

| Token | Typical use |
|-------|-------------|
| `spacing_xs` | Tight gaps between related lines |
| `spacing_sm` | Inside rows, between buttons in a row |
| `spacing_md` | Screen padding, card padding, duplicate-group gap |
| `spacing_lg` | Section breaks |

---

## 5. Empty states & visibility

Logic sends a view-state object (`ScanResult`, `ViewState`, `RecentState`, …) and the Fragment only sets visibility and submits rows:

```java
binding.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
binding.fileList.setVisibility(empty ? View.GONE : View.VISIBLE);
```

---

## 6. How to improve a screen safely

1. Open the layout under `res/layout/`.
2. Change only XML first; keep `android:id` names stable so ViewBinding still compiles.
3. Rebuild; if you **add** an id, use it from Java; if you **rename** an id, update Java.
4. Prefer tokens over magic numbers; keep flat rows and straight edges.
5. Test dark + light if you touch colours (`values` vs `values-night`).
6. Compile + unit test: `./gradlew :app:compileDebugJavaWithJavac :app:testDebugUnitTest`.

---

## 7. Files map

| Screen | Layout | Key widget |
|--------|--------|------------|
| Shell | `activity_main.xml` | `NavigationBarView` (`menu_bottom_nav.xml`) |
| Home | `fragment_home.xml` | Recent-by-day list, 4 shortcut buttons, options sidebar |
| Files | `fragment_files.xml` + `item_file.xml` | Search input, Up button, flat list rows, options sidebar |
| Storage | `fragment_storage.xml` | Ring chart + category rows, refresh |
| Transfer | `fragment_transfer.xml` | ToggleGroup + ViewFlipper, tabs, options sidebar |
| Cleaner | `fragment_cleaner.xml` + `item_cleaner_card.xml` + `item_file.xml` | Flat tabs, square utility tiles, flat duplicate/large lists |
| Internals | `fragment_internal.xml` | Read-only browser, flat list rows |
| Viewers | `activity_document.xml`, `activity_text_viewer.xml`, `activity_image.xml`, `activity_video.xml` | Toolbar + path + content |

---

## 8. Learning loop

1. Change one spacing or colour token.
2. Install debug APK (`./gradlew :app:assembleDebug` → `adb install -r ...`).
3. Note what feels better in dark + light.
4. Commit small UI diffs separately from logic diffs.

See [FRONTEND_IMPROVEMENTS.md](FRONTEND_IMPROVEMENTS.md) for the history of the Material 3 pass.
