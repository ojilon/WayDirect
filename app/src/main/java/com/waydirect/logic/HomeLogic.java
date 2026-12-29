package com.waydirect.logic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.waydirect.bridge.AppDirs;
import com.waydirect.bridge.NativeCache;
import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.PathCache;
import com.waydirect.bridge.RouteLogger;
import com.waydirect.screen.DaySection;
import com.waydirect.transfer.RecentTransfersStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Screen logic for Home: recent files grouped by day, appearance labels and
 * the recent-transfer hint.
 *
 * <p>Android lifecycle and ViewBinding stay in {@code HomeFragment}.
 */
public final class HomeLogic {

    private static final String ROUTE = "home";
    public static final String SHORTCUT_FILES = "files";
    public static final String SHORTCUT_TRANSFER = "transfer";
    public static final String SHORTCUT_STORAGE = "storage";
    public static final String SHORTCUT_TERMINAL = "terminal";

    public interface Listener {
        void onLoading(String statusText);
        void onResult(DaysResult result);
    }

    public static final class DaysResult {
        public final List<DaySection> days;
        public final String statusText;

        public DaysResult(List<DaySection> days, String statusText) {
            this.days = days;
            this.statusText = statusText;
        }
    }

    /** Start indexing and grouping; callbacks are delivered on the main thread. */
    public void loadDays(Context context, Listener listener) {
        listener.onLoading("Indexing files…");
        RouteLogger.step(context, ROUTE, "loadFilesByDay", "start");

        String root = AppDirs.externalRoot().getPath();
        NativeEngine.buildIndexAsync(context, root, buildRaw -> {
            RouteLogger.step(context, ROUTE, "index_built", truncate(buildRaw, 120));
            groupIndexedDays(context, listener);
        });
    }

    private void groupIndexedDays(Context context, Listener listener) {
        NativeEngine.groupIndexByDayAsync(context, 14, 50, groupRaw -> {
            String json = readGroupedJson(context, groupRaw);
            DaysResult result = parseDaysJson(context, json);
            new Handler(Looper.getMainLooper()).post(() -> listener.onResult(result));
        });
    }

    private String readGroupedJson(Context context, String groupRaw) {
        String path = PathCache.envelopePath(groupRaw);
        String json = PathCache.readFile(path);
        if (json == null) {
            json = PathCache.readFile(NativeCache.filesByDayPath(context));
        }
        return json;
    }

    /** JSON (from native file) → day sections + status line. */
    private DaysResult parseDaysJson(Context context, String json) {
        if (json == null || json.isEmpty()) {
            RouteLogger.warn(context, ROUTE, "no_day_data");
            return new DaysResult(new ArrayList<>(), "No day data yet");
        }
        try {
            JSONObject root = new JSONObject(json);
            if (root.has("error")) {
                String error = root.optString("error");
                RouteLogger.error(context, ROUTE, error);
                return new DaysResult(new ArrayList<>(), "Error: " + error);
            }

            List<DaySection> days = parseDaySections(root.optJSONArray("days"));
            String status = days.isEmpty() ? "No recent files" : (days.size() + " day(s)");
            RouteLogger.step(context, ROUTE, "days_ok", "count=" + days.size());
            return new DaysResult(days, status);
        } catch (Exception e) {
            RouteLogger.error(context, ROUTE, "parse " + e.getMessage());
            return new DaysResult(new ArrayList<>(), "Failed to parse day list");
        }
    }

    private static List<DaySection> parseDaySections(JSONArray days) throws Exception {
        // TODO: candidate for native/ (grouped day payload could be parsed deeper)
        List<DaySection> sections = new ArrayList<>();
        if (days == null) {
            return sections;
        }
        for (int i = 0; i < days.length(); i++) {
            JSONObject dayObject = days.getJSONObject(i);
            DaySection section = new DaySection(dayObject.optString("day", ""));
            JSONArray files = dayObject.optJSONArray("files");
            if (files != null) {
                for (int j = 0; j < files.length(); j++) {
                    JSONObject fileObject = files.getJSONObject(j);
                    section.files.add(new DaySection.FileEntry(
                            fileObject.optString("path", ""),
                            fileObject.optString("name", ""),
                            fileObject.optString("kind", "other"),
                            fileObject.optLong("size", 0),
                            fileObject.optLong("mtime", 0)
                    ));
                }
            }
            sections.add(section);
        }
        return sections;
    }

    public String recentTransferHint(Context context) {
        List<RecentTransfersStore.Entry> list = RecentTransfersStore.load(context);
        if (list.isEmpty()) {
            return "No recent transfers";
        }
        RecentTransfersStore.Entry latest = list.get(0);
        return (latest.download ? "↓ " : "↑ ") + latest.name + " · and "
                + Math.max(0, list.size() - 1) + " more";
    }

    // -------------------------------------------------------------------------
    // Shortcuts, sidebar text and appearance
    // -------------------------------------------------------------------------

    public ShortcutAction onShortcut(String shortcutId) {
        if (SHORTCUT_FILES.equals(shortcutId)) {
            return new ShortcutAction(SHORTCUT_FILES, null);
        }
        if (SHORTCUT_TRANSFER.equals(shortcutId)) {
            return new ShortcutAction(SHORTCUT_TRANSFER, null);
        }
        if (SHORTCUT_STORAGE.equals(shortcutId)) {
            return new ShortcutAction(SHORTCUT_STORAGE, null);
        }
        return new ShortcutAction(null, "Terminal – coming soon");
    }

    public String seeMoreText(DaySection section) {
        return "See more: " + section.day + " (" + section.files.size() + " files)";
    }

    public String sidebarTitle() {
        return "Home options";
    }

    public AppearanceUi.State initialAppearance(Context context) {
        return AppearanceUi.initial(context);
    }

    public AppearanceUi.State cycleTheme(Context context) {
        return AppearanceUi.cycleTheme(context);
    }

    public AppearanceUi.State toggleBlur(Context context) {
        return AppearanceUi.toggleBlur(context);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "null";
        }
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    public static final class ShortcutAction {
        /** Screen name to switch to, or null to show a message instead. */
        public final String screenName;
        public final String message;

        ShortcutAction(String screenName, String message) {
            this.screenName = screenName;
            this.message = message;
        }
    }
}
