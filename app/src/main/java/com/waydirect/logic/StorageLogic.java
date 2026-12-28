package com.waydirect.logic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.waydirect.bridge.RouteLogger;
import com.waydirect.bridge.Stats;
import com.waydirect.bridge.StatsSnapshot;
import com.waydirect.util.FormatSizes;

import org.json.JSONObject;

/**
 * Screen logic for Storage: request/parse the snapshot and pre-format the
 * numbers shown by the Fragment.
 */
public final class StorageLogic {

    private static final String ROUTE = "storage";

    public interface Listener {
        void onLoading();
        void onResult(StorageView view);
    }

    /** Pre-formatted storage screen data; the Fragment only sets views. */
    public static final class StorageView {
        public final boolean ok;
        public final String summary;
        public final String free;
        public final String images;
        public final String videos;
        public final String audio;
        public final String documents;
        public final String system;
        public final String others;
        public final String total;
        public final long imagesBytes;
        public final long videosBytes;
        public final long audioBytes;
        public final long documentsBytes;
        public final long systemBytes;
        public final long othersBytes;

        private StorageView(boolean ok, String summary, String free,
                            String images, String videos, String audio,
                            String documents, String system, String others, String total,
                            long imagesBytes, long videosBytes, long audioBytes,
                            long documentsBytes, long systemBytes, long othersBytes) {
            this.ok = ok;
            this.summary = summary;
            this.free = free;
            this.images = images;
            this.videos = videos;
            this.audio = audio;
            this.documents = documents;
            this.system = system;
            this.others = others;
            this.total = total;
            this.imagesBytes = imagesBytes;
            this.videosBytes = videosBytes;
            this.audioBytes = audioBytes;
            this.documentsBytes = documentsBytes;
            this.systemBytes = systemBytes;
            this.othersBytes = othersBytes;
        }

        static StorageView error(String summary, String free) {
            return new StorageView(false, summary, free,
                    "", "", "", "", "", "", "",
                    0, 0, 0, 0, 0, 0);
        }
    }

    /** Request a snapshot and deliver the parsed result on the main thread. */
    public void loadStats(Context context, boolean force, Listener listener) {
        listener.onLoading();
        RouteLogger.step(context, ROUTE, "ui_loadStats", "force=" + force);
        Stats.requestSnapshot(context, force, rawJson -> {
            StorageView view = parseStats(context, rawJson);
            new Handler(Looper.getMainLooper()).post(() -> listener.onResult(view));
        });
    }

    private StorageView parseStats(Context context, String rawJson) {
        try {
            if (rawJson != null && (rawJson.contains("\"error\"") || looksLikeErrorStatus(rawJson))) {
                String reason = extractReason(rawJson);
                RouteLogger.error(context, ROUTE, "ui_error " + reason);
                return StorageView.error(
                        "Storage unavailable: " + reason,
                        "Pull refresh or check Internals → logs/storage");
            }

            StatsSnapshot snapshot = StatsSnapshot.parse(rawJson);
            String summary = FormatSizes.of(snapshot.usedBytes)
                    + " used of " + FormatSizes.of(snapshot.totalBytes);
            String free = FormatSizes.of(snapshot.freeBytes) + " free";

            RouteLogger.step(context, ROUTE, "ui_ok", "used=" + snapshot.usedBytes);
            return new StorageView(
                    true,
                    summary,
                    free,
                    FormatSizes.of(snapshot.images),
                    FormatSizes.of(snapshot.videos),
                    FormatSizes.of(snapshot.audio),
                    FormatSizes.of(snapshot.documents),
                    FormatSizes.of(snapshot.system),
                    FormatSizes.of(snapshot.others),
                    FormatSizes.of(snapshot.categoriesTotal()),
                    snapshot.images,
                    snapshot.videos,
                    snapshot.audio,
                    snapshot.documents,
                    snapshot.system,
                    snapshot.others);
        } catch (Exception e) {
            RouteLogger.error(context, ROUTE,
                    "ui_parse " + e.getMessage() + " raw=" + truncate(rawJson, 200));
            String reason = extractReason(rawJson);
            if (reason.isEmpty()) {
                reason = e.getMessage() != null ? e.getMessage() : "parse_error";
            }
            return StorageView.error("Storage error: " + reason, "See logs/storage for details");
        }
    }

    private static boolean looksLikeErrorStatus(String json) {
        try {
            JSONObject object = new JSONObject(json);
            return "error".equalsIgnoreCase(object.optString("status", ""));
        } catch (Exception e) {
            return false;
        }
    }

    /** Pull error / reason / status from native JSON when present. */
    private static String extractReason(String json) {
        if (json == null || json.isEmpty()) return "empty_response";
        try {
            JSONObject object = new JSONObject(json);
            if (object.has("reason")) return object.optString("reason", "error");
            if (object.has("error")) return object.optString("error", "error");
            if ("error".equalsIgnoreCase(object.optString("status", ""))) {
                return object.optString("message", "status_error");
            }
        } catch (Exception ignored) {
        }
        return "";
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

    private static String truncate(String value, int max) {
        if (value == null) return "null";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }
}
