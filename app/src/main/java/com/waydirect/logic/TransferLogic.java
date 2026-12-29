package com.waydirect.logic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.waydirect.R;
import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.PathCache;
import com.waydirect.bridge.PathRegistry;
import com.waydirect.bridge.RouteLogger;
import com.waydirect.network.NetworkCallback;
import com.waydirect.network.NetworkManager;
import com.waydirect.screen.BrowseSession;
import com.waydirect.screen.FileItem;
import com.waydirect.storage.FileIndexer;
import com.waydirect.transfer.RecentTransfersStore;
import com.waydirect.transfer.TransferController;
import com.waydirect.transfer.TransferQueue;
import com.waydirect.util.FormatSizes;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Screen logic for Transfer: connection, download/upload, local search,
 * browse-folder picker, recent history and the session queue.
 */
public final class TransferLogic {

    private static final String ROUTE = "transfer";

    public interface Listener {
        void onLog(String line);
        void onConnectionStatus(String text);
        void onTransferButtonsEnabled(boolean enabled);
        void onSessionStats(String text);
        void onBandwidthHint(String text);
        void onSessionRows(List<FileItem> rows);
        void onQueueActive(boolean active);
        void onQueueStatus(String text);
        void onRecentRows(RecentState state);
        void onBrowseRows(String path, List<FileItem> rows);
        void onSearchHint(String hint);
        void onSearchRows(List<FileItem> rows, String hint);
        void onToast(String message);
        void onUploadMatches(UploadMatchPrompt prompt);
    }

    public interface UploadDone {
        void onDone(boolean ok);
    }

    private long sessionSentBytes = 0;
    private long sessionReceivedBytes = 0;

    private String savePath = FileIndexer.getDefaultSavePath();
    private String browsePath = BrowseSession.transferBrowsePath;
    private String browseFilterQuery = "";

    private final List<FileItem> browseFiles = new ArrayList<>();
    private final List<FileItem> searchResultRows = new ArrayList<>();
    private final List<String> searchNavStack = new ArrayList<>();

    private volatile boolean queueCancelled = false;

    public TransferLogic() {
        if (browsePath == null) {
            browsePath = FileIndexer.getDefaultSavePath();
        }
    }

    public String targetLabel() {
        return "Target: " + Config.HOST + ":" + Config.PORT;
    }

    public String initialConnectionStatus() {
        return "Not tested";
    }

    public int initialTabId() {
        return R.id.tab_transfer;
    }

    public int transferTabId() {
        return R.id.tab_transfer;
    }

    public int browseTabId() {
        return R.id.tab_browse;
    }

    public int flipperChildForTab(int tabId) {
        if (tabId == R.id.tab_guide) return 0;
        if (tabId == R.id.tab_transfer) return 1;
        if (tabId == R.id.tab_search) return 2;
        if (tabId == R.id.tab_browse) return 3;
        if (tabId == R.id.tab_network) return 4;
        return 0;
    }

    public String savePath() {
        return savePath;
    }

    public String savePathLabel() {
        return "Save to: " + savePath;
    }

    public String browsePath() {
        return browsePath;
    }

    public String sessionStatsText() {
        return "Sent: " + FormatSizes.of(sessionSentBytes)
                + " · Received: " + FormatSizes.of(sessionReceivedBytes);
    }

    // -------------------------------------------------------------------------
    // Session queue and recent history
    // -------------------------------------------------------------------------

    public void refreshSession(Context context, Listener listener) {
        List<FileItem> rows = new ArrayList<>();
        for (TransferQueue.Entry entry : TransferQueue.entries(context)) {
            File file = new File(entry.path);
            rows.add(new FileItem(file.getName(), entry.path, entry.status, false, 0));
        }
        listener.onSessionRows(rows);
    }

    public void refreshRecent(Context context, Listener listener) {
        listener.onRecentRows(new RecentState(recentRows(context), "No transfers yet"));
    }

    private List<FileItem> recentRows(Context context) {
        List<RecentTransfersStore.Entry> entries = RecentTransfersStore.load(context);
        List<FileItem> items = new ArrayList<>();
        for (RecentTransfersStore.Entry entry : entries) {
            String details = (entry.download ? "Download" : "Upload") + " · " + entry.detail;
            items.add(new FileItem(entry.name, entry.detail, details, false, 0));
        }
        return items;
    }

    private void recordSuccess(Context context, Listener listener,
                               boolean download, String name, String detail) {
        RecentTransfersStore.add(context, download, name, detail);
        refreshRecent(context, listener);
        RouteLogger.step(context, ROUTE, download ? "download_ok" : "upload_ok", name);
    }

    // -------------------------------------------------------------------------
    // Browse (save-folder picker)
    // -------------------------------------------------------------------------

    public void loadBrowseDirectory(String path, Listener listener) {
        browsePath = path;
        BrowseSession.transferBrowsePath = path;

        // TODO: candidate for native/ (folder walk for the save-folder picker)
        List<FileItem> items = new ArrayList<>();
        File[] children = new File(path).listFiles();
        if (children != null) {
            Arrays.sort(children, Comparator
                    .comparing((File file) -> !file.isDirectory())
                    .thenComparing(file -> file.getName().toLowerCase()));
            for (File child : children) {
                if (child.isDirectory()) {
                    items.add(new FileItem(child.getName(), child.getAbsolutePath(), "Folder", true, 0));
                }
            }
        }

        String parent = FileNames.parent(path);
        if (!path.equals(FileIndexer.DEFAULT_ROOT) && !parent.isEmpty()) {
            items.add(0, new FileItem("..", parent, "Up", true, 0));
        }

        browseFiles.clear();
        browseFiles.addAll(items);
        listener.onBrowseRows(path, filterBrowse(browseFilterQuery));
    }

    public List<FileItem> setBrowseFilter(String query) {
        browseFilterQuery = query != null ? query : "";
        return filterBrowse(browseFilterQuery);
    }

    private List<FileItem> filterBrowse(String query) {
        if (query == null || query.trim().isEmpty()) {
            return new ArrayList<>(browseFiles);
        }
        String needle = query.trim().toLowerCase();
        List<FileItem> filtered = new ArrayList<>();
        for (FileItem item : browseFiles) {
            if (item.name.toLowerCase().contains(needle)) {
                filtered.add(item);
            }
        }
        return filtered;
    }

    public void browseUp(Listener listener) {
        File parent = new File(browsePath).getParentFile();
        if (parent != null) {
            loadBrowseDirectory(parent.getAbsolutePath(), listener);
        } else {
            listener.onToast("Already at the top");
        }
    }

    /** Map a tap on a browse row to a folder to open, or null for a no-op. */
    public BrowseAction onBrowseRowClick(FileItem item) {
        return item.directory ? BrowseAction.browse(item.path) : BrowseAction.none();
    }

    /** Map a long press on a browse row to choosing its folder as the save path. */
    public BrowseAction onBrowseRowLongClick(FileItem item) {
        return item.directory
                ? BrowseAction.selectFolder(item.path, "Save folder: " + item.name)
                : BrowseAction.none();
    }

    public void setSavePath(String path) {
        savePath = path;
    }

    /** Set the save folder to the browsed folder and return the toast message. */
    public String useBrowseFolder() {
        savePath = browsePath;
        return "Save folder set";
    }

    // -------------------------------------------------------------------------
    // Search tab (index-backed)
    // -------------------------------------------------------------------------

    public void searchTab(Context context, String rawQuery, Listener listener) {
        String query = rawQuery != null ? rawQuery.trim() : "";
        if (query.isEmpty()) {
            listener.onToast("Enter a name to search");
            return;
        }

        RouteLogger.step(context, ROUTE, "search_tab", query);
        listener.onSearchHint("Searching…");
        searchNavStack.clear();

        NativeEngine.indexMetaAsync(rawMeta -> {
            if (isIndexMissing(rawMeta)) {
                listener.onSearchHint("Index missing — building…");
                NativeEngine.buildIndexAsync(context, FileIndexer.DEFAULT_ROOT,
                        rawBuild -> doSearchTab(context, query, listener));
            } else {
                doSearchTab(context, query, listener);
            }
        });
    }

    private void doSearchTab(Context context, String query, Listener listener) {
        String dir = PathRegistry.moduleDir(context, "search");
        if (dir.isEmpty()) {
            listener.onSearchHint("Storage not ready");
            return;
        }

        String out = dir + "/transfer-tab-matches.json";
        PathCache.remember("transfer-tab-search", out);
        NativeEngine.searchIndexAsync(context, query, 80, out, rawJson -> {
            if ("busy".equals(PathCache.reason(rawJson))) {
                listener.onSearchHint("Search busy — try again");
                return;
            }
            String content = PathCache.readFile(PathCache.envelopePath(rawJson));
            renderSearchResults(content, listener);
        });
    }

    private void renderSearchResults(String content, Listener listener) {
        List<FileItem> rows = new ArrayList<>();
        List<String> folders = new ArrayList<>();
        if (content != null) {
            try {
                JSONArray array = new JSONObject(content).optJSONArray("matches");
                if (array != null) {
                    for (int i = 0; i < array.length(); i++) {
                        String path = array.getString(i);
                        File file = new File(path);
                        boolean isDir = file.isDirectory();
                        rows.add(new FileItem(
                                file.getName(),
                                path,
                                isDir ? "Folder — tap to browse" : "File",
                                isDir,
                                0));
                        String parent = file.getParent();
                        if (parent != null && !folders.contains(parent)) {
                            folders.add(parent);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        for (String folder : folders) {
            File file = new File(folder);
            rows.add(new FileItem(file.getName(), folder, "Folder — tap to browse", true, 0));
        }

        searchResultRows.clear();
        searchResultRows.addAll(rows);
        searchNavStack.clear();
        listener.onSearchRows(rows, searchHintFor(rows));
    }

    private static String searchHintFor(List<FileItem> rows) {
        return rows.isEmpty()
                ? "No matches — try Refresh index"
                : rows.size() + " result(s)";
    }

    /** Folder path when a search row should be browsed; null for plain files. */
    public String folderPathForSearchRow(FileItem item) {
        return item.directory ? item.path : null;
    }

    public String selectionButtonText(boolean selectionMode) {
        return selectionMode ? "Cancel" : "Select";
    }

    public String sendButtonText(int selectedCount) {
        return selectedCount > 0 ? "Send (" + selectedCount + ")" : "Send";
    }

    public boolean canSendSelection(int selectedCount) {
        return selectedCount > 0;
    }

    /** Independent folder stack for the Search tab — results persist underneath. */
    public void enterSearchFolder(String path, Listener listener) {
        searchNavStack.add(path);
        listSearchFolder(path, listener);
    }

    public void searchUp(Listener listener) {
        if (searchNavStack.isEmpty()) {
            listener.onToast("Already showing results");
            return;
        }
        searchNavStack.remove(searchNavStack.size() - 1);
        if (searchNavStack.isEmpty()) {
            listener.onSearchRows(new ArrayList<>(searchResultRows), searchHintFor(searchResultRows));
        } else {
            listSearchFolder(searchNavStack.get(searchNavStack.size() - 1), listener);
        }
    }

    private void listSearchFolder(String path, Listener listener) {
        // TODO: candidate for native/ (folder walk for search-result browsing)
        List<FileItem> rows = new ArrayList<>();
        File[] children = new File(path).listFiles();
        if (children != null) {
            Arrays.sort(children, Comparator
                    .comparing((File file) -> !file.isDirectory())
                    .thenComparing(file -> file.getName().toLowerCase()));
            for (File child : children) {
                if (child.isDirectory()) {
                    rows.add(new FileItem(child.getName(), child.getAbsolutePath(), "Folder", true, 0));
                } else {
                    rows.add(new FileItem(
                            child.getName(),
                            child.getAbsolutePath(),
                            FormatSizes.of(child.length()),
                            false,
                            child.length()));
                }
            }
        }
        listener.onSearchRows(rows, path);
    }

    // -------------------------------------------------------------------------
    // Index helpers
    // -------------------------------------------------------------------------

    public void ensureIndexWarm(Context context) {
        NativeEngine.indexMetaAsync(rawMeta -> {
            if (isIndexMissing(rawMeta)) {
                RouteLogger.step(context, ROUTE, "index", "warm_build");
                NativeEngine.buildIndexAsync(context, FileIndexer.DEFAULT_ROOT, null);
            }
        });
    }

    public void refreshIndexer(Context context, Listener listener) {
        RouteLogger.step(context, ROUTE, "ui", "refreshIndexer");
        RouteLogger.step(context, ROUTE, "index", "refresh");
        listener.onLog("Refreshing index…");
        NativeEngine.buildIndexAsync(context, FileIndexer.DEFAULT_ROOT,
                raw -> postToMain(() -> listener.onLog("Index refresh finished")));
    }

    private static boolean isIndexMissing(String rawMeta) {
        if (rawMeta == null || rawMeta.isEmpty()) return true;
        try {
            JSONObject object = new JSONObject(rawMeta);
            return !object.optBoolean("ready", false);
        } catch (Exception e) {
            return true;
        }
    }

    // -------------------------------------------------------------------------
    // Connection / listener
    // -------------------------------------------------------------------------

    public void testConnection(Context context, Listener listener) {
        RouteLogger.step(context, ROUTE, "ui", "testConnection");
        listener.onConnectionStatus("Testing…");
        new Thread(() -> {
            boolean ok = false;
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(Config.HOST, Config.PORT), 2500);
                ok = true;
            } catch (Exception ignored) {
            }
            boolean finalOk = ok;
            postToMain(() -> {
                listener.onConnectionStatus(finalOk ? "Reachable" : "Unreachable");
                RouteLogger.step(context, ROUTE, "connection", finalOk ? "ok" : "fail");
            });
        }).start();
    }

    public void startListener(Context context, Listener listener) {
        RouteLogger.step(context, ROUTE, "ui", "startListener");
        RouteLogger.step(context, ROUTE, "listener", "start");
        listener.onLog("Starting listener…");
        TransferController.startServerListener(Config.PORT, status -> postToMain(() -> {
            String message = status != null
                    ? ("Listener: " + status.getStatus() + " port=" + status.getPort())
                    : "Listener: unknown";
            listener.onLog(message);
            listener.onConnectionStatus(message);
            RouteLogger.step(context, ROUTE, "listener_done", message);
        }));
    }

    // -------------------------------------------------------------------------
    // Download / upload
    // -------------------------------------------------------------------------

    public void download(Context context, String rawName, Listener listener) {
        RouteLogger.step(context, ROUTE, "ui", "download");
        String name = rawName != null ? rawName.trim() : "";
        if (name.isEmpty()) {
            listener.onToast("Enter a remote file name");
            return;
        }

        RouteLogger.step(context, ROUTE, "download_start", name);
        String destination = savePath;
        listener.onLog("Downloading \"" + name + "\" → " + destination);
        listener.onTransferButtonsEnabled(false);
        long started = System.currentTimeMillis();

        File workingDir = new File(destination);
        if (!workingDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            workingDir.mkdirs();
        }

        String command = "download " + name;
        NetworkManager.processProtocolCommand(command, workingDir, new NetworkCallback() {
            @Override
            public void onConsoleUpdate(String outputText) {
                postToMain(() -> listener.onLog(outputText));
            }

            @Override
            public void onOperationComplete(String finalResult) {
                long elapsed = Math.max(1, System.currentTimeMillis() - started);
                postToMain(() -> handleDownloadComplete(
                        context, listener, name, destination, workingDir, elapsed, finalResult));
            }
        });
    }

    private void handleDownloadComplete(Context context, Listener listener,
                                        String name, String destination, File workingDir,
                                        long elapsed, String finalResult) {
        listener.onLog(finalResult);
        listener.onTransferButtonsEnabled(true);

        if (finalResult != null && finalResult.toLowerCase().contains("success")) {
            File file = new File(workingDir, name);
            long bytes = file.exists() ? file.length() : 0;
            sessionReceivedBytes += bytes;
            listener.onSessionStats(sessionStatsText());
            if (bytes > 0) {
                double kbps = (bytes / 1024.0) / (elapsed / 1000.0);
                listener.onBandwidthHint(
                        String.format("Last transfer ~ %.1f KB/s (%d ms)", kbps, elapsed));
            }
            recordSuccess(context, listener, true, name, destination);
        } else {
            RouteLogger.step(context, ROUTE, "download_fail", name);
        }
    }

    public void uploadSearch(Context context, String rawName, Listener listener) {
        RouteLogger.step(context, ROUTE, "ui", "uploadSearch");
        String name = rawName != null ? rawName.trim() : "";
        if (name.isEmpty()) {
            listener.onToast("Enter a file name to search");
            return;
        }

        listener.onLog("Searching index for \"" + name + "\"…");
        listener.onTransferButtonsEnabled(false);
        RouteLogger.step(context, ROUTE, "upload_search", name);

        NativeEngine.indexMetaAsync(rawMeta -> {
            if (isIndexMissing(rawMeta)) {
                listener.onLog("Index missing — building first…");
                NativeEngine.buildIndexAsync(context, FileIndexer.DEFAULT_ROOT,
                        rawBuild -> doUploadSearch(context, name, listener));
            } else {
                doUploadSearch(context, name, listener);
            }
        });
    }

    private void doUploadSearch(Context context, String name, Listener listener) {
        String dir = PathRegistry.moduleDir(context, "search");
        if (dir.isEmpty()) {
            listener.onTransferButtonsEnabled(true);
            listener.onToast("Storage not ready");
            return;
        }

        String out = dir + "/transfer-matches.json";
        PathCache.remember("transfer-search", out);
        NativeEngine.searchIndexAsync(context, name, 50, out, rawJson -> {
            listener.onTransferButtonsEnabled(true);
            if ("busy".equals(PathCache.reason(rawJson))) {
                listener.onToast("Search busy — try again");
                return;
            }
            List<String> matches = parseIndexMatches(
                    PathCache.readFile(PathCache.envelopePath(rawJson)));
            if (matches.isEmpty()) {
                listener.onLog("No local files matched \"" + name + "\"");
                listener.onToast("No matches — try Refresh index");
                return;
            }
            listener.onUploadMatches(buildMatchPrompt(matches));
        });
    }

    private static UploadMatchPrompt buildMatchPrompt(List<String> matches) {
        String[] labels = new String[matches.size()];
        for (int i = 0; i < matches.size(); i++) {
            File file = new File(matches.get(i));
            labels[i] = file.getName() + "  ·  " + file.getParent();
        }
        String singlePath = matches.size() == 1 ? matches.get(0) : null;
        String singleMessage = singlePath != null
                ? new File(singlePath).getName() + "\n\n" + singlePath
                : null;
        return new UploadMatchPrompt(
                singlePath,
                "Upload this file?",
                singleMessage,
                "Choose file to upload (" + matches.size() + ")",
                labels,
                matches);
    }

    private static List<String> parseIndexMatches(String content) {
        List<String> matches = new ArrayList<>();
        if (content == null) return matches;
        try {
            JSONArray array = new JSONObject(content).optJSONArray("matches");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    matches.add(array.getString(i));
                }
            }
        } catch (Exception ignored) {
        }
        return matches;
    }

    private List<String> filesToUpload(List<String> paths) {
        List<String> files = new ArrayList<>();
        if (paths == null) return files;
        for (String path : paths) {
            if (path == null) continue;
            File file = new File(path);
            if (file.isDirectory()) {
                collectFilesUnder(file, files);
            } else if (file.isFile()) {
                files.add(path);
            }
        }
        return files;
    }

    /** Depth-first collect of files under a directory (sorted per folder). */
    private static void collectFilesUnder(File dir, List<String> out) {
        if (dir == null || !dir.isDirectory()) return;
        // TODO: candidate for native/ (recursive folder walk for multi-send)
        File[] children = dir.listFiles();
        if (children == null) return;
        Arrays.sort(children, Comparator.comparing(file -> file.getName().toLowerCase()));
        for (File child : children) {
            if (child.isDirectory()) {
                collectFilesUnder(child, out);
            } else if (child.isFile()) {
                out.add(child.getAbsolutePath());
            }
        }
    }

    /** Expand selected rows into files and start the queue; false when nothing was ticked. */
    public boolean uploadSelected(Context context, List<String> selected, Listener listener) {
        List<String> files = filesToUpload(selected);
        if (files.isEmpty()) {
            listener.onToast("Tick files to send first");
            return false;
        }
        uploadPaths(context, files, listener);
        return true;
    }

    private void uploadPaths(Context context, List<String> paths, Listener listener) {
        if (paths == null || paths.isEmpty()) return;
        if (!TransferQueue.save(context, paths)) {
            listener.onToast("Cannot save queue");
            return;
        }

        queueCancelled = false;
        listener.onQueueActive(true);
        listener.onQueueStatus("Queued " + paths.size());
        RouteLogger.step(context, ROUTE, "queue_start", paths.size() + " files");
        refreshSession(context, listener);
        uploadNext(context, 0, paths, 0, listener);
    }

    private void uploadNext(Context context, int index, List<String> paths,
                            int sent, Listener listener) {
        if (queueCancelled) {
            queueCancelled = false;
            listener.onQueueActive(false);
            listener.onQueueStatus("Cancelled · " + sent + " sent");
            RouteLogger.step(context, ROUTE, "queue", "cancelled after " + sent);
            refreshSession(context, listener);
            return;
        }
        if (index >= paths.size()) {
            listener.onQueueActive(false);
            listener.onQueueStatus("Done · " + sent + " of " + paths.size());
            refreshSession(context, listener);
            RouteLogger.step(context, ROUTE, "queue", "done " + sent + "/" + paths.size());
            return;
        }

        String path = paths.get(index);
        listener.onQueueStatus("Uploading " + new File(path).getName()
                + " (" + (index + 1) + "/" + paths.size() + ")");
        TransferQueue.setStatus(context, path, "sending");
        refreshSession(context, listener);
        uploadFile(context, path, listener, ok -> {
            TransferQueue.setStatus(context, path, ok ? "done" : "failed");
            refreshSession(context, listener);
            uploadNext(context, index + 1, paths, ok ? sent + 1 : sent, listener);
        });
    }

    public void cancelQueue(Context context, Listener listener) {
        queueCancelled = true;
        RouteLogger.step(context, ROUTE, "queue", "cancelRequested");
        listener.onToast("Finishing current file…");
    }

    public void uploadFile(Context context, String absolutePath,
                           Listener listener, UploadDone onDone) {
        File local = new File(absolutePath);
        if (!local.isFile()) {
            listener.onToast("Not a file");
            if (onDone != null) onDone.onDone(false);
            return;
        }

        RouteLogger.step(context, ROUTE, "upload_start", local.getName());
        listener.onLog("Uploading " + local.getName());
        listener.onTransferButtonsEnabled(false);
        long started = System.currentTimeMillis();
        File parent = local.getParentFile();

        String command = "upload " + local.getName();
        NetworkManager.processProtocolCommand(command, parent, new NetworkCallback() {
            @Override
            public void onConsoleUpdate(String outputText) {
                postToMain(() -> listener.onLog(outputText));
            }

            @Override
            public void onOperationComplete(String finalResult) {
                long elapsed = Math.max(1, System.currentTimeMillis() - started);
                postToMain(() -> handleUploadComplete(
                        context, listener, local, absolutePath, elapsed, finalResult, onDone));
            }
        });
    }

    private void handleUploadComplete(Context context, Listener listener,
                                      File local, String absolutePath, long elapsed,
                                      String finalResult, UploadDone onDone) {
        listener.onLog(finalResult);
        listener.onTransferButtonsEnabled(true);

        boolean ok = finalResult != null && finalResult.toLowerCase().contains("success");
        if (ok) {
            long bytes = local.exists() ? local.length() : 0;
            sessionSentBytes += bytes;
            listener.onSessionStats(sessionStatsText());
            if (bytes > 0) {
                double kbps = (bytes / 1024.0) / (elapsed / 1000.0);
                listener.onBandwidthHint(
                        String.format("Last transfer ~ %.1f KB/s (%d ms)", kbps, elapsed));
            }
            recordSuccess(context, listener, false, local.getName(), absolutePath);
        } else {
            RouteLogger.step(context, ROUTE, "upload_fail", local.getName());
        }
        if (onDone != null) onDone.onDone(ok);
    }

    // -------------------------------------------------------------------------
    // Appearance sidebar
    // -------------------------------------------------------------------------

    public AppearanceUi.State initialAppearance(Context context) {
        return AppearanceUi.initial(context);
    }

    public AppearanceUi.State cycleTheme(Context context) {
        return AppearanceUi.cycleTheme(context);
    }

    public AppearanceUi.State toggleBlur(Context context) {
        return AppearanceUi.toggleBlur(context);
    }

    private static void postToMain(Runnable action) {
        new Handler(Looper.getMainLooper()).post(action);
    }

    public static final class RecentState {
        public final List<FileItem> rows;
        public final String emptyText;

        RecentState(List<FileItem> rows, String emptyText) {
            this.rows = rows;
            this.emptyText = emptyText;
        }
    }

    public static final class BrowseAction {
        public final String path;
        public final String message;

        private BrowseAction(String path, String message) {
            this.path = path;
            this.message = message;
        }

        static BrowseAction none() {
            return new BrowseAction(null, null);
        }

        static BrowseAction browse(String path) {
            return new BrowseAction(path, null);
        }

        static BrowseAction selectFolder(String path, String message) {
            return new BrowseAction(path, message);
        }
    }

    public static final class UploadMatchPrompt {
        /** Non-null when the search found exactly one file. */
        public final String singlePath;
        public final String singleTitle;
        public final String singleMessage;
        public final String pickerTitle;
        public final String[] labels;
        public final List<String> paths;

        UploadMatchPrompt(String singlePath, String singleTitle, String singleMessage,
                          String pickerTitle, String[] labels, List<String> paths) {
            this.singlePath = singlePath;
            this.singleTitle = singleTitle;
            this.singleMessage = singleMessage;
            this.pickerTitle = pickerTitle;
            this.labels = labels;
            this.paths = paths;
        }
    }
}
