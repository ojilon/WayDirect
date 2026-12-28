package com.waydirect.logic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.waydirect.bridge.NativeCache;
import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.PathCache;
import com.waydirect.bridge.PathRegistry;
import com.waydirect.bridge.RouteLogger;
import com.waydirect.screen.FileItem;
import com.waydirect.storage.FileMutator;
import com.waydirect.util.FormatSizes;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Screen logic for Cleaner: duplicate scan, large-file scan and trash moves.
 *
 * <p>Parsing, keeper selection and row formatting stay here; the Fragment only
 * renders returned results and confirms user actions.
 */
public final class CleanerLogic {

    private static final String ROUTE = "cleaner";
    private static final String ROOT = "/storage/emulated/0";
    private static final String DUPLICATES_JOB = "duplicates";
    private static final String LARGE_JOB = "large-files";
    private static final long LARGE_MIN_BYTES = 10L * 1024 * 1024;

    public interface Listener {
        void onDuplicateScanStarted();
        void onDuplicatesResult(ScanResult result);
        void onLargeScanStarted();
        void onLargeResult(ScanResult result);
    }

    public static final class ScanResult {
        /** Null means leave the current adapter contents unchanged. */
        public final List<FileItem> items;
        /** Non-null shows the empty-state label with this text. */
        public final String emptyText;
        /** Optional toast message. */
        public final String message;

        public ScanResult(List<FileItem> items, String emptyText, String message) {
            this.items = items;
            this.emptyText = emptyText;
            this.message = message;
        }
    }

    private final List<List<DuplicateEntry>> groups = new ArrayList<>();
    private String keepRule = "newest";
    private int largeCount = 0;

    public void scanDuplicates(Context context, Listener listener) {
        RouteLogger.step(context, ROUTE, "scan_duplicates", ROOT);
        String dir = PathRegistry.moduleDir(context, "cleaner");
        if (dir.isEmpty()) {
            listener.onDuplicatesResult(new ScanResult(null, "Storage not ready", null));
            return;
        }

        String out = dir + "/duplicates.json";
        PathCache.remember(DUPLICATES_JOB, out);
        listener.onDuplicateScanStarted();

        // TODO: candidate for native/ (scan itself already runs natively)
        NativeEngine.findDuplicatesAsync(ROOT, out, rawJson -> {
            if ("busy".equals(PathCache.reason(rawJson))) {
                postToMain(() -> listener.onDuplicatesResult(
                        new ScanResult(null, null, "Scan already running")));
                return;
            }
            String content = PathCache.readFile(PathCache.envelopePath(rawJson));
            if (content == null) {
                postToMain(() -> listener.onDuplicatesResult(
                        new ScanResult(null, "Scan failed", null)));
                return;
            }
            ScanResult result = parseDuplicatesContent(content);
            postToMain(() -> listener.onDuplicatesResult(result));
        });
    }

    private ScanResult parseDuplicatesContent(String content) {
        groups.clear();
        List<FileItem> flat = new ArrayList<>();
        String message = null;

        try {
            JSONObject root = new JSONObject(content);
            JSONArray dupGroups = root.optJSONArray("duplicate_groups");
            if (dupGroups != null) {
                for (int g = 0; g < dupGroups.length(); g++) {
                    JSONArray group = dupGroups.getJSONArray(g);
                    List<DuplicateEntry> entries = parseDuplicateGroup(group);
                    if (entries.size() < 2) continue;

                    groups.add(entries);
                    int keeper = pickKeeper(entries, keepRule);
                    for (int i = 0; i < entries.size(); i++) {
                        DuplicateEntry entry = entries.get(i);
                        String name = fileName(entry.path);
                        String mark = (i == keeper)
                                ? "KEEP? "
                                : "Copy " + (i + 1) + " of " + entries.size();
                        flat.add(new FileItem(
                                name,
                                entry.path,
                                mark + " · " + FormatSizes.of(entry.size)
                                        + " · " + formatDate(entry.mtime),
                                false,
                                entry.size));
                    }
                }
            }

            // Related files: same normalized name, different versions.
            // Display only — no keeper, no delete affordance beyond open.
            JSONArray related = root.optJSONArray("related_groups");
            if (related != null) {
                for (int g = 0; g < related.length(); g++) {
                    JSONObject relatedGroup = related.optJSONObject(g);
                    if (relatedGroup == null) continue;

                    String key = relatedGroup.optString("key", "");
                    JSONArray files = relatedGroup.optJSONArray("files");
                    if (files == null || files.length() < 2) continue;

                    for (int i = 0; i < files.length(); i++) {
                        JSONObject object = files.optJSONObject(i);
                        if (object == null) continue;

                        String path = object.optString("path", "");
                        if (path.isEmpty()) continue;

                        long size = object.optLong("size", 0);
                        long mtime = object.optLong("mtime", 0);
                        flat.add(new FileItem(
                                fileName(path),
                                path,
                                "Related to '" + key + "' · " + FormatSizes.of(size)
                                        + " · " + formatDate(mtime) + " · review only",
                                false,
                                size));
                    }
                }
            }
        } catch (JSONException e) {
            message = "Failed to parse duplicates";
        }

        String emptyText = flat.isEmpty() ? "No duplicates found" : null;
        return new ScanResult(flat, emptyText, message);
    }

    private static List<DuplicateEntry> parseDuplicateGroup(JSONArray group) {
        List<DuplicateEntry> entries = new ArrayList<>();
        for (int i = 0; i < group.length(); i++) {
            Object raw = group.opt(i);
            DuplicateEntry entry;
            if (raw instanceof JSONObject) {
                JSONObject object = (JSONObject) raw;
                entry = new DuplicateEntry(
                        object.optString("path", ""),
                        object.optLong("size", 0),
                        object.optLong("mtime", 0));
            } else {
                // Legacy v1 shape: bare path strings.
                entry = new DuplicateEntry(group.optString(i, ""), 0, 0);
            }
            if (!entry.path.isEmpty()) {
                entries.add(entry);
            }
        }
        return entries;
    }

    public void scanLargeFiles(Context context, Listener listener) {
        RouteLogger.step(context, ROUTE, "scan_large", ROOT);
        String dir = PathRegistry.moduleDir(context, "cleaner");
        if (dir.isEmpty()) {
            listener.onLargeResult(new ScanResult(null, "Storage not ready", null));
            return;
        }

        String out = dir + "/large-files.json";
        PathCache.remember(LARGE_JOB, out);
        listener.onLargeScanStarted();

        // TODO: candidate for native/ (scan itself already runs natively)
        NativeEngine.findLargeFilesAsync(ROOT, LARGE_MIN_BYTES, 50, out, rawJson -> {
            if ("busy".equals(PathCache.reason(rawJson))) {
                postToMain(() -> listener.onLargeResult(
                        new ScanResult(null, null, "Scan already running")));
                return;
            }
            String content = PathCache.readFile(PathCache.envelopePath(rawJson));
            if (content == null) {
                postToMain(() -> listener.onLargeResult(
                        new ScanResult(null, "Scan failed", null)));
                return;
            }
            ScanResult result = parseLargeFilesContent(content);
            postToMain(() -> listener.onLargeResult(result));
        });
    }

    private ScanResult parseLargeFilesContent(String content) {
        List<FileItem> items = new ArrayList<>();
        String message = null;
        try {
            JSONObject root = new JSONObject(content);
            JSONArray files = root.optJSONArray("files");
            if (files != null) {
                for (int i = 0; i < files.length(); i++) {
                    JSONObject object = files.getJSONObject(i);
                    long size = object.optLong("size", 0);
                    items.add(new FileItem(
                            object.getString("name"),
                            object.getString("path"),
                            FormatSizes.of(size),
                            false,
                            size));
                }
            }
        } catch (JSONException e) {
            message = "Failed to parse large files";
        }

        largeCount = items.size();
        String emptyText = items.isEmpty()
                ? "No files ≥ " + FormatSizes.of(LARGE_MIN_BYTES)
                : null;
        return new ScanResult(items, emptyText, message);
    }

    public FileMutator.Result moveToTrash(Context context, FileItem item) {
        String trashRoot = PathRegistry.root(context) + "/trash";
        FileMutator.Result result = FileMutator.moveToTrash(item.path, trashRoot);
        if (result.ok) {
            NativeCache.invalidateStatsSnapshot(context);
        }
        return result;
    }

    public String duplicateCardStatus() {
        if (groups.isEmpty()) {
            return "No duplicates";
        }
        int duplicateFiles = 0;
        for (List<DuplicateEntry> group : groups) {
            duplicateFiles += group.size();
        }
        return groups.size() + " groups · " + duplicateFiles + " files";
    }

    public String largeCardStatus() {
        return largeCount == 0
                ? "Files over 10 MB"
                : largeCount + " files ≥ 10 MB";
    }

    private static String fileName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String formatDate(long mtimeUnix) {
        if (mtimeUnix <= 0) return "unknown date";
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            return format.format(new Date(mtimeUnix * 1000));
        } catch (Exception e) {
            return "unknown date";
        }
    }

    /** Keeper suggestion only — user still confirms. shortest = shortest full path. */
    private static int pickKeeper(List<DuplicateEntry> entries, String rule) {
        if (entries.isEmpty()) return 0;
        int best = 0;
        for (int i = 1; i < entries.size(); i++) {
            DuplicateEntry a = entries.get(best);
            DuplicateEntry b = entries.get(i);
            if ("oldest".equals(rule)) {
                long am = a.mtime == 0 ? Long.MAX_VALUE : a.mtime;
                long bm = b.mtime == 0 ? Long.MAX_VALUE : b.mtime;
                if (bm < am) best = i;
            } else if ("shortest".equals(rule)) {
                if (b.path.length() < a.path.length()) best = i;
            } else { // "newest" default
                if (b.mtime > a.mtime) best = i;
            }
        }
        return best;
    }

    public String themeLabel(Context context) {
        return "Theme: " + ThemePrefs.currentLabel(context);
    }

    public String themeButtonText(Context context) {
        return "Cycle theme (" + ThemePrefs.currentLabel(context) + ")";
    }

    public String cycleTheme(Context context) {
        return ThemePrefs.cycle(context);
    }

    public String blurLabel(Context context) {
        if (!GlassBlur.isSupported()) {
            return "Glass blur: N/A (API < 31)";
        }
        boolean enabled = ThemePrefs.isBlurEnabled(context);
        return enabled ? "Glass blur: On" : "Glass blur: Off";
    }

    public String blurButtonText() {
        return GlassBlur.isSupported() ? "Toggle glass blur" : "Blur unavailable";
    }

    /** Toggle blur and return the toast message; returns null if unsupported. */
    public String toggleBlur(Context context) {
        if (!GlassBlur.isSupported()) {
            return null;
        }
        boolean enabled = ThemePrefs.toggleBlur(context);
        return enabled ? "Glass blur on" : "Glass blur off";
    }

    private static void postToMain(Runnable action) {
        new Handler(Looper.getMainLooper()).post(action);
    }

    /** One exact-duplicate file with eraser info. */
    private static final class DuplicateEntry {
        final String path;
        final long size;
        final long mtime;

        DuplicateEntry(String path, long size, long mtime) {
            this.path = path;
            this.size = size;
            this.mtime = mtime;
        }
    }
}
