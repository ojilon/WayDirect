package com.waydirect.logic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.waydirect.bridge.AppDirs;
import com.waydirect.bridge.NativeCache;
import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.PathCache;
import com.waydirect.bridge.PathRegistry;
import com.waydirect.bridge.RouteLogger;
import com.waydirect.screen.BrowseSession;
import com.waydirect.screen.FileItem;
import com.waydirect.storage.FileMutator;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Screen logic for Files: directory listing, search, file operations and
 * drawer destination paths.
 *
 * <p>Callbacks are delivered on the main thread; the Fragment only renders.
 */
public final class FilesLogic {

    private static final String ROUTE = "files";
    private static final int ACTION_LIST_FILES = 3;
    private static final String SEARCH_JOB = "search";

    public interface Listener {
        void onDirectoryLoaded(DirectoryResult result);
        void onSearchStarted(SearchStart start);
        void onSearchFinished(SearchResult result);
        void onMessage(String message);
    }

    public static final class DirectoryResult {
        public final String path;
        public final List<FileItem> items;
        public final String message;

        public DirectoryResult(String path, List<FileItem> items, String message) {
            this.path = path;
            this.items = items;
            this.message = message;
        }
    }

    public static final class SearchStart {
        public final String query;
        public final List<FileItem> cachedItems;

        public SearchStart(String query, List<FileItem> cachedItems) {
            this.query = query;
            this.cachedItems = cachedItems;
        }
    }

    public static final class SearchResult {
        public final String query;
        public final List<FileItem> items;
        public final String headerText;
        public final String message;

        public SearchResult(String query, List<FileItem> items, String headerText, String message) {
            this.query = query;
            this.items = items;
            this.headerText = headerText;
            this.message = message;
        }
    }

    private String currentPath = BrowseSession.filesCurrentPath;
    private volatile String activeSearchQuery;

    /** Start the screen with the last browsed path, or the external root. */
    public void onScreenShown(Context context, Listener listener) {
        if (currentPath == null) {
            currentPath = AppDirs.externalRoot().getPath();
        }
        loadDirectory(context, currentPath, listener);
    }

    public String currentPath() {
        return currentPath;
    }

    public String parentPath() {
        return parentOfPath(currentPath);
    }

    public String parentOfPath(String path) {
        if (path == null) return null;
        int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : null;
    }

    public void loadDirectory(Context context, String path, Listener listener) {
        currentPath = path;
        BrowseSession.filesCurrentPath = path;
        RouteLogger.step(context, ROUTE, "loadDirectory", path);

        NativeEngine.processActionAsync(ACTION_LIST_FILES, path, rawJson -> {
            DirectoryResult result = parseSimpleFileList(rawJson, path);
            postToMain(() -> listener.onDirectoryLoaded(result));
        });
    }

    private static DirectoryResult parseSimpleFileList(String rawJson, String parentPath) {
        List<FileItem> items = new ArrayList<>();
        String message = null;
        try {
            JSONObject root = new JSONObject(rawJson);
            if (root.has("error")) {
                message = "Error: " + root.getString("error");
                return new DirectoryResult(parentPath, items, message);
            }

            JSONArray files = root.optJSONArray("files");
            if (files != null) {
                for (int i = 0; i < files.length(); i++) {
                    String name = files.getString(i);
                    String fullPath = parentPath.endsWith("/")
                            ? parentPath + name
                            : parentPath + "/" + name;
                    boolean isDir = !name.contains(".");
                    String details = isDir ? "Folder" : "File";
                    items.add(new FileItem(name, fullPath, details, isDir, 0));
                }
            }
        } catch (JSONException e) {
            message = "Failed to parse file list";
        }
        return new DirectoryResult(parentPath, items, message);
    }

    public void search(Context context, String query, Listener listener) {
        RouteLogger.step(context, ROUTE, "search", query);
        String dir = PathRegistry.moduleDir(context, "search");
        if (dir.isEmpty()) {
            listener.onMessage("Storage not ready");
            return;
        }

        String out = dir + "/results.json";
        PathCache.remember(SEARCH_JOB, out);
        activeSearchQuery = query;

        String cachedContent = PathCache.readFile(PathCache.previous(SEARCH_JOB));
        List<FileItem> cachedItems = new ArrayList<>();
        if (cachedContent != null) {
            cachedItems = parseSearchResult(query, cachedContent).items;
        }
        listener.onSearchStarted(new SearchStart(query, cachedItems));

        runSearch(context, query, out, true, listener);
    }

    private void runSearch(Context context, String query, String out, boolean mayRetry,
                           Listener listener) {
        // TODO: candidate for native/ (search indexing already runs natively; retry stays here)
        NativeEngine.searchFilesAsync(currentPath, query, out, rawJson -> {
            if (!query.equals(activeSearchQuery)) {
                return;
            }
            if ("busy".equals(PathCache.reason(rawJson))) {
                if (mayRetry) {
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        if (query.equals(activeSearchQuery)) {
                            runSearch(context, query, out, false, listener);
                        }
                    }, 400);
                }
                return;
            }

            String content = PathCache.readFile(PathCache.envelopePath(rawJson));
            if (content == null) {
                postToMain(() -> listener.onMessage("Search failed"));
                return;
            }

            SearchResult result = parseSearchResult(query, content);
            postToMain(() -> listener.onSearchFinished(result));
        });
    }

    private static SearchResult parseSearchResult(String query, String rawJson) {
        List<FileItem> items = new ArrayList<>();
        String message = null;
        try {
            JSONObject root = new JSONObject(rawJson);

            JSONArray exact = root.optJSONArray("exact_matches");
            if (exact != null) {
                for (int i = 0; i < exact.length(); i++) {
                    JSONObject o = exact.getJSONObject(i);
                    boolean isDir = o.optBoolean("is_dir", false);
                    items.add(new FileItem(
                            o.getString("name"),
                            o.getString("path"),
                            isDir ? "Folder · exact match" : "File · exact match",
                            isDir,
                            0));
                }
            }

            JSONArray related = root.optJSONArray("related_matches");
            if (related != null) {
                for (int i = 0; i < related.length(); i++) {
                    JSONObject o = related.getJSONObject(i);
                    boolean isDir = o.optBoolean("is_dir", false);
                    items.add(new FileItem(
                            o.getString("name"),
                            o.getString("path"),
                            isDir ? "Folder · related" : "File · related",
                            isDir,
                            0));
                }
            }
        } catch (JSONException e) {
            message = "Failed to parse search results";
        }

        String headerText = items.isEmpty()
                ? "No results for \"" + query + "\""
                : "Results for \"" + query + "\"";
        return new SearchResult(query, items, headerText, message);
    }

    public FileMutator.Result createEntry(boolean folder, String name) {
        return folder
                ? FileMutator.createDirectory(currentPath, name)
                : FileMutator.createFile(currentPath, name);
    }

    public FileMutator.Result rename(FileItem item, String newName) {
        return FileMutator.rename(item.path, newName);
    }

    public FileMutator.Result delete(Context context, FileItem item) {
        FileMutator.Result result = FileMutator.delete(item.path);
        if (result.ok) {
            NativeCache.invalidateStatsSnapshot(context);
        }
        return result;
    }

    public String externalRootPath() {
        return AppDirs.externalRoot().getPath();
    }

    public String downloadsPath() {
        return AppDirs.downloadDir().getPath();
    }

    public String imagesPath() {
        return AppDirs.dcimDir().getPath();
    }

    public String videosPath() {
        return AppDirs.moviesDir().getPath();
    }

    public String documentsPath() {
        return AppDirs.documentsDir().getPath();
    }

    public String themeLabel(Context context) {
        return "Theme: " + ThemePrefs.currentLabel(context);
    }

    public String cycleTheme(Context context) {
        return ThemePrefs.cycle(context);
    }

    private static void postToMain(Runnable action) {
        new Handler(Looper.getMainLooper()).post(action);
    }
}
