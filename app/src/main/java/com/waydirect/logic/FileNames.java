package com.waydirect.logic;

/** Pure Java path-name helpers shared by screen logic and viewer screens. */
public final class FileNames {

    /** File name after the last slash; returns the input when there is none. */
    public static String of(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        if (slash < 0 || slash == path.length() - 1) return path;
        return path.substring(slash + 1);
    }

    /** Parent directory of a slash-separated path, or "" when there is none. */
    public static String parent(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : "";
    }

    private FileNames() {}
}
