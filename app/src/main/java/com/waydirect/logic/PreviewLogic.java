package com.waydirect.logic;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pure Java parsing/formatting for read-only file previews.
 *
 * <p>Both viewer screens hand the native ACTION_READ_TEXT_FILE JSON to
 * {@link #parse(String, String)} and render the returned text.
 */
public final class PreviewLogic {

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
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        if (slash >= 0 && slash < path.length() - 1) {
            return path.substring(slash + 1);
        }
        return path;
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
