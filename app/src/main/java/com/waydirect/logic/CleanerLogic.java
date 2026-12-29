package com.waydirect.logic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.waydirect.R;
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
 * Screen logic for Cleaner: the whole flow of duplicate/large-file scanning,
 * status text, card states, appearance controls and trash moves.
 *
 * <p>The Fragment creates the logic instance, wires events to these methods
 * and renders the returned view-state objects.
 */
public final class CleanerLogic {

    private static final String ROUTE = "cleaner";
    private static final String ROOT = "/storage/emulated/0";
    private static final String DUPLICATES_JOB = "duplicates";
    private static final String LARGE_JOB = "large-files";
    private static final long LARGE_MIN_BYTES = 10L * 1024 * 1024;

    private final List<List<DuplicateEntry>> groups = new ArrayList<>();
    private final String keepRule = "newest";
    private int largeCount = 0;
    private boolean largeScanRunning = false;

    // -------------------------------------------------------------------------
    // Duplicate scan
    // -------------------------------------------------------------------------

    public void scanDuplicates(Context context, Listener listener) {
        RouteLogger.step(context, ROUTE, "scan_duplicates", ROOT);
        String dir = PathRegistry.moduleDir(context, "cleaner");
        if (dir.isEmpty()) {
            listener.onDuplicatesUpdate(statusUpdate(null, "Storage not ready", null, false));
            return;
        }

        String out = dir + "/duplicates.json";
        PathCache.remember(DUPLICATES_JOB, out);
        listener.onDuplicatesUpdate(scanningUpdate("Scanning…"));

        // TODO: candidate for native/ (scan itself already runs natively)
        NativeEngine.findDuplicatesAsync(ROOT, out, rawJson -> {
            if ("busy".equals(PathCache.reason(rawJson))) {
                deliver(() -> listener.onDuplicatesUpdate(
                        statusUpdate(null, null, "Scan already running", false)));
                return;
            }
            String content = PathCache.readFile(PathCache.envelopePath(rawJson));
            if (content == null) {
                deliver(() -> listener.onDuplicatesUpdate(
                        statusUpdate(null, "Scan failed", null, false)));
                return;
            }
            ScanResult result = parseDuplicatesContent(content);
            deliver(() -> listener.onDuplicatesUpdate(result));
        });
    }

    private ScanResult parseDuplicatesContent(String content) {
        groups.clear();
        List<FileItem> rows = new ArrayList<>();
        String message = null;

        try {
            JSONObject root = new JSONObject(content);
            appendDuplicateGroups(root.optJSONArray("duplicate_groups"), rows);
            appendRelatedGroups(root.optJSONArray("related_groups"), rows);
        } catch (JSONException e) {
            message = "Failed to parse duplicates";
        }

        String emptyText = rows.isEmpty() ? "No duplicates found" : null;
        return finishedUpdate(rows, emptyText, message);
    }

    private void appendDuplicateGroups(JSONArray dupGroups, List<FileItem> rows) {
        if (dupGroups == null) return;
        for (int g = 0; g < dupGroups.length(); g++) {
            JSONArray group = dupGroups.optJSONArray(g);
            if (group == null) continue;
            List<DuplicateEntry> entries = parseDuplicateGroup(group);
            if (entries.size() < 2) continue;

            groups.add(entries);
            int keeper = pickKeeper(entries, keepRule);
            for (int i = 0; i < entries.size(); i++) {
                DuplicateEntry entry = entries.get(i);
                String mark = (i == keeper)
                        ? "KEEP? "
                        : "Copy " + (i + 1) + " of " + entries.size();
                rows.add(new FileItem(
                        FileNames.of(entry.path),
                        entry.path,
                        mark + " · " + FormatSizes.of(entry.size)
                                + " · " + formatDate(entry.mtime),
                        false,
                        entry.size));
            }
        }
    }

    /** Related files: same normalized name, different versions — review only. */
    private void appendRelatedGroups(JSONArray related, List<FileItem> rows) {
        if (related == null) return;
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
                rows.add(new FileItem(
                        FileNames.of(path),
                        path,
                        "Related to '" + key + "' · " + FormatSizes.of(size)
                                + " · " + formatDate(mtime) + " · review only",
                        false,
                        size));
            }
        }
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

    // -------------------------------------------------------------------------
    // Large-file scan
    // -------------------------------------------------------------------------

    public void scanLargeFiles(Context context, Listener listener) {
        RouteLogger.step(context, ROUTE, "scan_large", ROOT);
        String dir = PathRegistry.moduleDir(context, "cleaner");
        if (dir.isEmpty()) {
            listener.onLargeUpdate(statusUpdate(null, "Storage not ready", null, false));
            return;
        }

        String out = dir + "/large-files.json";
        PathCache.remember(LARGE_JOB, out);
        largeScanRunning = true;
        listener.onLargeUpdate(scanningUpdate("Scanning…"));

        // TODO: candidate for native/ (scan itself already runs natively)
        NativeEngine.findLargeFilesAsync(ROOT, LARGE_MIN_BYTES, 50, out, rawJson -> {
            if ("busy".equals(PathCache.reason(rawJson))) {
                largeScanRunning = false;
                deliver(() -> listener.onLargeUpdate(
                        statusUpdate(null, null, "Scan already running", true)));
                return;
            }
            String content = PathCache.readFile(PathCache.envelopePath(rawJson));
            if (content == null) {
                largeScanRunning = false;
                deliver(() -> listener.onLargeUpdate(
                        statusUpdate(null, "Scan failed", null, true)));
                return;
            }
            ScanResult result = parseLargeFilesContent(content);
            largeScanRunning = false;
            deliver(() -> listener.onLargeUpdate(result));
        });
    }

    private ScanResult parseLargeFilesContent(String content) {
        List<FileItem> rows = new ArrayList<>();
        String message = null;
        try {
            JSONObject root = new JSONObject(content);
            JSONArray files = root.optJSONArray("files");
            if (files != null) {
                for (int i = 0; i < files.length(); i++) {
                    JSONObject object = files.getJSONObject(i);
                    long size = object.optLong("size", 0);
                    rows.add(new FileItem(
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

        largeCount = rows.size();
        String emptyText = rows.isEmpty()
                ? "No files ≥ " + FormatSizes.of(LARGE_MIN_BYTES)
                : null;
        return finishedUpdate(rows, emptyText, message);
    }

    // -------------------------------------------------------------------------
    // Trash moves and confirmation text
    // -------------------------------------------------------------------------

    public ConfirmPrompt deletePrompt(FileItem item, boolean largeFile) {
        if (largeFile) {
            return new ConfirmPrompt(
                    "Move large file to holding?",
                    item.name + "\n" + item.details,
                    "Move to holding",
                    ScanTarget.LARGE);
        }
        return new ConfirmPrompt(
                "Move this copy to holding?",
                item.path + "\nHeld 30 days under files/WayDirect/trash — not permanent.",
                "Move to holding",
                ScanTarget.DUPLICATES);
    }

    public TrashResult moveToTrash(Context context, FileItem item, ScanTarget rescan) {
        String trashRoot = PathRegistry.root(context) + "/trash";
        FileMutator.Result result = FileMutator.moveToTrash(item.path, trashRoot);
        if (result.ok) {
            NativeCache.invalidateStatsSnapshot(context);
        }
        return new TrashResult(result.ok, result.message, result.ok ? rescan : null);
    }

    // -------------------------------------------------------------------------
    // Card grid and tabs
    // -------------------------------------------------------------------------

    public List<CardSpec> cardSpecs() {
        List<CardSpec> specs = new ArrayList<>();
        specs.add(new CardSpec("Duplicates", R.drawable.ic_nav_cleaner,
                "Find repeated files", true));
        specs.add(new CardSpec("Large files", R.drawable.ic_file,
                "Files over 10 MB", true));
        specs.add(new CardSpec("More soon", android.R.drawable.ic_menu_add,
                "New utilities land here", false));
        return specs;
    }

    public CardClick onCardClicked(int position) {
        if (position == 0) {
            return new CardClick(CardAction.DUPLICATES, R.id.tab_duplicates, null);
        }
        if (position == 1) {
            return new CardClick(CardAction.LARGE, R.id.tab_large, null);
        }
        return new CardClick(CardAction.MORE, 0, "More utilities coming");
    }

    public int initialTabId() {
        return R.id.tab_utilities;
    }

    public int flipperChildForTab(int tabId) {
        if (tabId == R.id.tab_duplicates) return 1;
        if (tabId == R.id.tab_large) return 2;
        return 0;
    }

    // -------------------------------------------------------------------------
    // Sidebar appearance controls
    // -------------------------------------------------------------------------

    public String sidebarTitle() {
        return "Cleaner options";
    }

    public AppearanceState initialAppearance(Context context) {
        return appearanceState(context, false, true, null);
    }

    public AppearanceState cycleTheme(Context context) {
        String label = AppearanceOptions.cycleTheme(context);
        return appearanceState(context, true, false, "Theme: " + label);
    }

    /** Returns a toast message, or null when glass blur is unavailable. */
    public AppearanceState toggleBlur(Context context) {
        String message = AppearanceOptions.toggleBlur(context);
        if (message == null) {
            return appearanceState(context, false, false, "Blur needs Android 12+");
        }
        return appearanceState(context, false, true, message);
    }

    private AppearanceState appearanceState(Context context, boolean themeChanged,
                                            boolean blurApplied, String toastMessage) {
        return new AppearanceState(
                AppearanceOptions.themeLabel(context),
                AppearanceOptions.themeButtonText(context),
                AppearanceOptions.blurLabel(context),
                AppearanceOptions.blurButtonText(),
                themeChanged,
                blurApplied,
                toastMessage);
    }

    // -------------------------------------------------------------------------
    // View-state builders and helpers
    // -------------------------------------------------------------------------

    private ScanResult scanningUpdate(String emptyText) {
        return statusUpdate(null, emptyText, null, !largeScanRunning);
    }

    private ScanResult statusUpdate(List<FileItem> items, String emptyText,
                                    String message, boolean scanLargeEnabled) {
        return new ScanResult(items, emptyText, message, scanLargeEnabled, null, null);
    }

    private ScanResult finishedUpdate(List<FileItem> items, String emptyText, String message) {
        return new ScanResult(
                items, emptyText, message, !largeScanRunning,
                duplicateCardStatus(), largeCardStatus());
    }

    private String duplicateCardStatus() {
        if (groups.isEmpty()) {
            return "No duplicates";
        }
        int duplicateFiles = 0;
        for (List<DuplicateEntry> group : groups) {
            duplicateFiles += group.size();
        }
        return groups.size() + " groups · " + duplicateFiles + " files";
    }

    private String largeCardStatus() {
        return largeCount == 0
                ? "Files over 10 MB"
                : largeCount + " files ≥ 10 MB";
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

    private static void deliver(Runnable action) {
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

    public enum ScanTarget { DUPLICATES, LARGE }
    public enum CardAction { DUPLICATES, LARGE, MORE }

    public interface Listener {
        void onDuplicatesUpdate(ScanResult result);
        void onLargeUpdate(ScanResult result);
    }

    /** One view-state update for either scan; null fields mean "leave unchanged". */
    public static final class ScanResult {
        public final List<FileItem> items;
        public final String emptyText;
        public final String message;
        public final boolean scanLargeEnabled;
        public final String duplicateCardStatus;
        public final String largeCardStatus;

        ScanResult(List<FileItem> items, String emptyText, String message,
                   boolean scanLargeEnabled, String duplicateCardStatus, String largeCardStatus) {
            this.items = items;
            this.emptyText = emptyText;
            this.message = message;
            this.scanLargeEnabled = scanLargeEnabled;
            this.duplicateCardStatus = duplicateCardStatus;
            this.largeCardStatus = largeCardStatus;
        }
    }

    public static final class CardSpec {
        public final String title;
        public final int iconRes;
        public final String status;
        public final boolean enabled;

        CardSpec(String title, int iconRes, String status, boolean enabled) {
            this.title = title;
            this.iconRes = iconRes;
            this.status = status;
            this.enabled = enabled;
        }
    }

    public static final class CardClick {
        public final CardAction action;
        public final int tabId;
        public final String message;

        CardClick(CardAction action, int tabId, String message) {
            this.action = action;
            this.tabId = tabId;
            this.message = message;
        }
    }

    public static final class ConfirmPrompt {
        public final String title;
        public final String message;
        public final String positiveLabel;
        public final ScanTarget rescan;

        ConfirmPrompt(String title, String message, String positiveLabel, ScanTarget rescan) {
            this.title = title;
            this.message = message;
            this.positiveLabel = positiveLabel;
            this.rescan = rescan;
        }
    }

    public static final class TrashResult {
        public final boolean ok;
        public final String message;
        public final ScanTarget rescan;

        TrashResult(boolean ok, String message, ScanTarget rescan) {
            this.ok = ok;
            this.message = message;
            this.rescan = rescan;
        }
    }

    public static final class AppearanceState {
        public final String themeLabel;
        public final String themeButtonText;
        public final String blurLabel;
        public final String blurButtonText;
        public final boolean themeChanged;
        public final boolean blurApplied;
        public final String toastMessage;

        AppearanceState(String themeLabel, String themeButtonText, String blurLabel,
                        String blurButtonText, boolean themeChanged, boolean blurApplied,
                        String toastMessage) {
            this.themeLabel = themeLabel;
            this.themeButtonText = themeButtonText;
            this.blurLabel = blurLabel;
            this.blurButtonText = blurButtonText;
            this.themeChanged = themeChanged;
            this.blurApplied = blurApplied;
            this.toastMessage = toastMessage;
        }
    }
}
