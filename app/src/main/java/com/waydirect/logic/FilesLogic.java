package com.waydirect.logic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.waydirect.R;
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
 * Screen logic for Files: directory listing, search, file operations, dialog
 * text and drawer destinations.
 *
 * <p>All flow and status text live here; the Fragment wires views to these
 * methods and renders the returned {@link ViewState} objects.
 */
public final class FilesLogic {

    private static final String ROUTE = "files";
    private static final int ACTION_LIST_FILES = 3;
    private static final String SEARCH_JOB = "search";

    private String currentPath = BrowseSession.filesCurrentPath;
    private volatile String activeSearchQuery;

    // -------------------------------------------------------------------------
    // Directory listing
    // -------------------------------------------------------------------------

    /** Start the screen with the last browsed path, or the external root. */
    public void onScreenShown(Context context, Listener listener) {
        if (currentPath == null) {
            currentPath = AppDirs.externalRoot().getPath();
        }
        loadDirectory(context, currentPath, listener);
    }

    public void loadDirectory(Context context, String path, Listener listener) {
        loadDirectory(context, path, listener, null);
    }

    private void loadDirectory(Context context, String path, Listener listener, String toastMessage) {
        currentPath = path;
        BrowseSession.filesCurrentPath = path;
        RouteLogger.step(context, ROUTE, "loadDirectory", path);

        ViewState loading = ViewState.directoryLoading(path, toastMessage);
        postToMain(() -> listener.onViewState(loading));

        NativeEngine.processActionAsync(ACTION_LIST_FILES, path, rawJson -> {
            ViewState loaded = parseSimpleFileList(rawJson, path);
            postToMain(() -> listener.onViewState(loaded));
        });
    }

    private static ViewState parseSimpleFileList(String rawJson, String parentPath) {
        List<FileItem> items = new ArrayList<>();
        String message = null;
        try {
            JSONObject root = new JSONObject(rawJson);
            if (root.has("error")) {
                message = "Error: " + root.getString("error");
                return ViewState.directoryLoaded(parentPath, items, message);
            }

            JSONArray files = root.optJSONArray("files");
            if (files != null) {
                for (int i = 0; i < files.length(); i++) {
                    String name = files.getString(i);
                    String fullPath = parentPath.endsWith("/")
                            ? parentPath + name
                            : parentPath + "/" + name;
                    boolean isDir = !name.contains(".");
                    items.add(new FileItem(name, fullPath, isDir ? "Folder" : "File", isDir, 0));
                }
            }
        } catch (JSONException e) {
            message = "Failed to parse file list";
        }
        return ViewState.directoryLoaded(parentPath, items, message);
    }

    public void goUp(Context context, Listener listener) {
        String parent = parentPath();
        if (parent == null) {
            postToMain(() -> listener.onViewState(ViewState.message("Already at the top")));
        } else {
            loadDirectory(context, parent, listener);
        }
    }

    // -------------------------------------------------------------------------
    // Search
    // -------------------------------------------------------------------------

    public void onSearchSubmitted(Context context, String rawQuery, Listener listener) {
        String query = rawQuery != null ? rawQuery.trim() : "";
        if (!query.isEmpty()) {
            search(context, query, listener);
        }
    }

    public void search(Context context, String query, Listener listener) {
        RouteLogger.step(context, ROUTE, "search", query);
        String dir = PathRegistry.moduleDir(context, "search");
        if (dir.isEmpty()) {
            postToMain(() -> listener.onViewState(ViewState.message("Storage not ready")));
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
        ViewState started = ViewState.searchStarted(cachedItems);
        postToMain(() -> listener.onViewState(started));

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
                postToMain(() -> listener.onViewState(ViewState.message("Search failed")));
                return;
            }

            ViewState result = parseSearchResult(query, content);
            postToMain(() -> listener.onViewState(result));
        });
    }

    private static ViewState parseSearchResult(String query, String rawJson) {
        List<FileItem> items = new ArrayList<>();
        String message = null;
        try {
            JSONObject root = new JSONObject(rawJson);
            appendMatchGroup(root.optJSONArray("exact_matches"), items, "exact match");
            appendMatchGroup(root.optJSONArray("related_matches"), items, "related");
        } catch (JSONException e) {
            message = "Failed to parse search results";
        }

        String headerText = items.isEmpty()
                ? "No results for \"" + query + "\""
                : "Results for \"" + query + "\"";
        return ViewState.searchFinished(items, headerText, message);
    }

    private static void appendMatchGroup(JSONArray matches, List<FileItem> items, String label) {
        if (matches == null) return;
        for (int i = 0; i < matches.length(); i++) {
            JSONObject match = matches.optJSONObject(i);
            if (match == null) continue;
            boolean isDir = match.optBoolean("is_dir", false);
            items.add(new FileItem(
                    match.optString("name", ""),
                    match.optString("path", ""),
                    (isDir ? "Folder · " : "File · ") + label,
                    isDir,
                    0));
        }
    }

    // -------------------------------------------------------------------------
    // File mutations (reload the directory on success)
    // -------------------------------------------------------------------------

    public void createEntry(Context context, boolean folder, String name, Listener listener) {
        FileMutator.Result result = folder
                ? FileMutator.createDirectory(currentPath, name)
                : FileMutator.createFile(currentPath, name);
        finishMutation(context, result, listener);
    }

    public void rename(Context context, FileItem item, String newName, Listener listener) {
        finishMutation(context, FileMutator.rename(item.path, newName), listener);
    }

    public void delete(Context context, FileItem item, Listener listener) {
        FileMutator.Result result = FileMutator.delete(item.path);
        if (result.ok) {
            NativeCache.invalidateStatsSnapshot(context);
        }
        finishMutation(context, result, listener);
    }

    private void finishMutation(Context context, FileMutator.Result result, Listener listener) {
        if (result.ok) {
            loadDirectory(context, currentPath, listener, result.message);
        } else {
            postToMain(() -> listener.onViewState(ViewState.message(result.message)));
        }
    }

    // -------------------------------------------------------------------------
    // Dialog text and choices
    // -------------------------------------------------------------------------

    /** Map a row tap to browsing a folder or opening a file. */
    public RowAction onRowClick(FileItem item) {
        return item.directory
                ? new RowAction(RowAction.Type.BROWSE, item.path)
                : new RowAction(RowAction.Type.OPEN, item.path);
    }

    public String[] createMenuOptions() {
        return new String[]{"New folder", "New file", "Cancel"};
    }

    public String createMenuTitle() {
        return "In " + currentPath;
    }

    /** True = new folder, false = new file, null = cancelled. */
    public Boolean createMenuChoice(int which) {
        if (which == 0) return Boolean.TRUE;
        if (which == 1) return Boolean.FALSE;
        return null;
    }

    public String createDialogTitle(boolean folder) {
        return folder ? "New folder" : "New file";
    }

    public String createInputHint(boolean folder) {
        return folder ? "Folder name" : "File name (e.g. notes.txt)";
    }

    public String renameDialogTitle() {
        return "Rename";
    }

    public String deleteDialogTitle() {
        return "Delete?";
    }

    public String deleteDialogMessage(FileItem item) {
        return item.name + (item.directory
                ? "\n\nFolder and all contents will be removed."
                : "");
    }

    public String[] itemOptions(FileItem item) {
        return item.directory
                ? new String[]{"Browse folder", "Rename", "Delete", "Cancel"}
                : new String[]{"Open file", "Open parent folder", "Rename", "Delete", "Cancel"};
    }

    /** Map a chosen option index to a named action. Null means cancel. */
    public ItemOption onItemOption(FileItem item, int which) {
        if (item.directory) {
            return switch (which) {
                case 0 -> new ItemOption(ItemAction.BROWSE_FOLDER, item.path);
                case 1 -> new ItemOption(ItemAction.RENAME, item.path);
                case 2 -> new ItemOption(ItemAction.DELETE, item.path);
                default -> null;
            };
        }
        return switch (which) {
            case 0 -> new ItemOption(ItemAction.OPEN_FILE, item.path);
            case 1 -> new ItemOption(ItemAction.OPEN_PARENT, parentOfPath(item.path));
            case 2 -> new ItemOption(ItemAction.RENAME, item.path);
            case 3 -> new ItemOption(ItemAction.DELETE, item.path);
            default -> null;
        };
    }

    // -------------------------------------------------------------------------
    // Drawer destinations
    // -------------------------------------------------------------------------

    public String themeMenuTitle(Context context) {
        return AppearanceOptions.themeLabel(context);
    }

    public DrawerAction onDrawerItemSelected(Context context, int menuId) {
        if (menuId == R.id.nav_theme) {
            return DrawerAction.theme(AppearanceUi.cycleTheme(context));
        }
        if (menuId == R.id.nav_browse || menuId == R.id.nav_internal) {
            return DrawerAction.path(externalRootPath());
        }
        if (menuId == R.id.nav_downloads) return DrawerAction.path(downloadsPath());
        if (menuId == R.id.nav_images) return DrawerAction.path(imagesPath());
        if (menuId == R.id.nav_videos) return DrawerAction.path(videosPath());
        if (menuId == R.id.nav_documents) return DrawerAction.path(documentsPath());
        if (menuId == R.id.nav_refresh) return DrawerAction.path(currentPath);
        if (menuId == R.id.nav_external) {
            return DrawerAction.message("External / SD – coming soon");
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Path helpers
    // -------------------------------------------------------------------------

    public String currentPath() {
        return currentPath;
    }

    public String parentPath() {
        return parentOfPath(currentPath);
    }

    public String parentOfPath(String path) {
        String parent = FileNames.parent(path);
        return parent.isEmpty() ? null : parent;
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

    private static void postToMain(Runnable action) {
        new Handler(Looper.getMainLooper()).post(action);
    }

    public interface Listener {
        void onViewState(ViewState state);
    }

    /** One view-state update; null fields mean "leave that view unchanged". */
    public static final class ViewState {
        public final String currentPath;
        public final List<FileItem> items;
        public final boolean submitItems;
        public final Boolean showEmpty;
        public final boolean hasHeaderState;
        public final String headerText;
        public final String message;

        private ViewState(String currentPath, List<FileItem> items, boolean submitItems,
                          Boolean showEmpty, boolean hasHeaderState, String headerText,
                          String message) {
            this.currentPath = currentPath;
            this.items = items;
            this.submitItems = submitItems;
            this.showEmpty = showEmpty;
            this.hasHeaderState = hasHeaderState;
            this.headerText = headerText;
            this.message = message;
        }

        static ViewState directoryLoading(String path, String message) {
            return new ViewState(path, null, false, false, true, null, message);
        }

        static ViewState directoryLoaded(String path, List<FileItem> items, String message) {
            boolean empty = items.isEmpty();
            return new ViewState(path, empty ? null : items, true, empty, true, null, message);
        }

        static ViewState searchStarted(List<FileItem> cachedItems) {
            return new ViewState(null, cachedItems.isEmpty() ? null : cachedItems,
                    !cachedItems.isEmpty(), false, true, "Searching…", null);
        }

        static ViewState searchFinished(List<FileItem> items, String headerText, String message) {
            boolean empty = items.isEmpty();
            return new ViewState(null, empty ? null : items, true, empty,
                    true, headerText, message);
        }

        static ViewState message(String message) {
            return new ViewState(null, null, false, null, false, null, message);
        }
    }

    public static final class RowAction {
        public enum Type { BROWSE, OPEN }

        public final Type type;
        public final String path;

        RowAction(Type type, String path) {
            this.type = type;
            this.path = path;
        }
    }

    public enum ItemAction { BROWSE_FOLDER, OPEN_FILE, OPEN_PARENT, RENAME, DELETE }

    public static final class ItemOption {
        public final ItemAction action;
        public final String path;

        ItemOption(ItemAction action, String path) {
            this.action = action;
            this.path = path;
        }
    }

    public static final class DrawerAction {
        public enum Type { PATH, THEME, MESSAGE }

        public final Type type;
        public final String path;
        public final AppearanceUi.State appearance;
        public final String message;

        private DrawerAction(Type type, String path, AppearanceUi.State appearance, String message) {
            this.type = type;
            this.path = path;
            this.appearance = appearance;
            this.message = message;
        }

        static DrawerAction path(String path) {
            return new DrawerAction(Type.PATH, path, null, null);
        }

        static DrawerAction theme(AppearanceUi.State appearance) {
            return new DrawerAction(Type.THEME, null, appearance, null);
        }

        static DrawerAction message(String message) {
            return new DrawerAction(Type.MESSAGE, null, null, message);
        }
    }
}
