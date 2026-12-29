package com.waydirect.logic;

import android.content.Context;

import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.RouteLogger;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Screen logic for read-only file previews: loading text, native read call,
 * route logging and pure JSON parsing/formatting.
 *
 * <p>Both viewer screens call {@link #load(Context, String, int, Listener)}
 * and render the returned {@link Preview}.
 */
public final class PreviewLogic {

    private static final String ROUTE = "preview";
    public static final int TEXT_MAX_BYTES = 256 * 1024;
    public static final int DOCUMENT_MAX_BYTES = 64 * 1024;

    public interface Listener {
        void onPreview(Preview preview);
    }

    public static String loadingText() {
        return "Reading…";
    }

    public static String missingPathToast() {
        return "No file path";
    }

    public static String missingDocumentPathToast() {
        return "No file path provided";
    }

    /** Run the native preview read (capped, binary refused) and deliver parsed text. */
    public static void load(Context context, String path, int maxBytes, Listener listener) {
        RouteLogger.step(context, ROUTE, "open", path);
        // TODO: candidate for native/ (preview read + formatting already run natively)
        NativeEngine.readTextFileAsync(path, maxBytes, rawJson -> {
            Preview preview = parse(rawJson, path);
            logPreview(context, preview);
            listener.onPreview(preview);
        });
    }

    private static void logPreview(Context context, Preview preview) {
        if (preview.parseError != null) {
            RouteLogger.error(context, ROUTE, "parse " + preview.parseError);
        } else if (preview.nativeError != null) {
            RouteLogger.error(context, ROUTE, "native_error " + preview.nativeError);
        } else {
            RouteLogger.step(context, ROUTE, "ok", "chars=" + preview.text.length());
        }
    }

    public static final class Preview {
        /** Ready-to-display text, including friendly error/empty messages. */
        public final String text;
        /** Native error key, or null when the read succeeded. */
        public final String nativeError;
        /** JSON parse failure detail, or null when parsing succeeded. */
        public final String parseError;

        public Preview(String text, String nativeError, String parseError) {
            this.text = text;
            this.nativeError = nativeError;
            this.parseError = parseError;
        }
    }

    public static String fileName(String path) {
        return FileNames.of(path);
    }

    /** Turn the native read-text JSON into display text. Never throws. */
    public static Preview parse(String rawJson, String path) {
        try {
            JSONObject data = new JSONObject(rawJson);
            if (data.has("error")) {
                String error = data.optString("error", "error");
                return new Preview("Cannot preview: " + error, error, null);
            }
            if (data.optBoolean("binary", false)) {
                return new Preview(
                        "Binary file — content withheld.\n\nSize: "
                                + data.optLong("size", 0) + " bytes",
                        null, null);
            }

            StringBuilder text = new StringBuilder();
            JSONArray lines = data.optJSONArray("lines");
            if (lines != null) {
                for (int i = 0; i < lines.length(); i++) {
                    if (i > 0) text.append('\n');
                    text.append(lines.optString(i));
                }
            } else if (data.has("text")) {
                text.append(data.optString("text", ""));
            }

            if (data.optBoolean("truncated", false)) {
                text.append("\n\n… truncated after ")
                        .append(data.optLong("size", 0))
                        .append(" bytes");
            }

            String body = text.length() == 0 ? "(empty file)" : text.toString();
            if (path != null && path.toLowerCase().endsWith(".json")) {
                body = prettyJson(body);
            }
            return new Preview(body, null, null);
        } catch (Exception e) {
            return new Preview("Cannot preview this file.", null, e.getMessage());
        }
    }

    /** Light pretty-print for JSON files; returns the input unchanged on failure. */
    static String prettyJson(String raw) {
        try {
            String trimmed = raw.trim();
            if (trimmed.startsWith("{")) {
                return new JSONObject(trimmed).toString(2);
            }
            if (trimmed.startsWith("[")) {
                return new JSONArray(trimmed).toString(2);
            }
        } catch (Exception ignored) {
        }
        return raw;
    }

    private PreviewLogic() {}
}
