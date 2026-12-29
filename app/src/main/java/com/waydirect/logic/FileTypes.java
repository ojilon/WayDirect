package com.waydirect.logic;

import java.util.Locale;

/** Pure Java classification of a file path by extension for viewer selection. */
public final class FileTypes {

    public enum Kind { IMAGE, VIDEO, TEXT, DOCUMENT }

    public static Kind kindOf(String path) {
        if (path == null) return Kind.DOCUMENT;
        String lower = path.toLowerCase(Locale.US);
        int dot = lower.lastIndexOf('.');
        String ext = dot >= 0 ? lower.substring(dot + 1) : "";

        switch (ext) {
            case "jpg":
            case "jpeg":
            case "png":
            case "webp":
            case "gif":
            case "bmp":
                return Kind.IMAGE;

            case "mp4":
            case "mkv":
            case "webm":
            case "3gp":
            case "avi":
                return Kind.VIDEO;

            case "txt":
            case "text":
            case "log":
            case "md":
            case "markdown":
            case "json":
            case "html":
            case "htm":
            case "xml":
            case "csv":
            case "tsv":
            case "yml":
            case "yaml":
            case "toml":
            case "ini":
            case "conf":
            case "odin":
            case "java":
            case "c":
            case "h":
            case "cpp":
            case "hpp":
            case "kt":
            case "py":
            case "js":
            case "ts":
            case "css":
            case "sh":
            case "bat":
            case "gradle":
            case "properties":
                return Kind.TEXT;

            default:
                return Kind.DOCUMENT;
        }
    }

    private FileTypes() {}
}
