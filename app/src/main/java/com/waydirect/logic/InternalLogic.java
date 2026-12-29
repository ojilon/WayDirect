package com.waydirect.logic;

import com.waydirect.util.FormatSizes;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure-Java logic for the private app home browser (Internal screen).
 *
 * <p>No Android types: the Fragment renders returned state and opens viewers.
 */
public final class InternalLogic {

    public static final class Entry {
        public final String name;
        public final String path;
        public final String details;
        public final boolean directory;
        public final long sizeBytes;

        public Entry(String name, String path, String details, boolean directory, long sizeBytes) {
            this.name = name;
            this.path = path;
            this.details = details;
            this.directory = directory;
            this.sizeBytes = sizeBytes;
        }
    }

    public static final class DirectoryState {
        public final String path;
        public final boolean canGoUp;
        public final boolean isEmpty;
        public final List<Entry> entries;

        public DirectoryState(String path, boolean canGoUp, List<Entry> entries) {
            this.path = path;
            this.canGoUp = canGoUp;
            this.isEmpty = entries.isEmpty();
            this.entries = entries;
        }
    }

    public enum EntryAction { OPEN_FOLDER, OPEN_VIEWER }

    private File root;
    private File current;

    public InternalLogic(String rootPath) {
        root = new File(rootPath == null ? "" : rootPath);
        current = root;
    }

    /** Called when the screen becomes visible. */
    public DirectoryState onScreenShown() {
        return readCurrentDirectory();
    }

    /** Called after native app paths have been initialised. */
    public DirectoryState onRootResolved(String rootPath) {
        root = new File(rootPath == null ? "" : rootPath);
        if (!isUnderRoot(current)) {
            current = root;
        }
        return readCurrentDirectory();
    }

    /** Move up one folder if still inside the app home. */
    public DirectoryState userTappedUp() {
        File parent = current.getParentFile();
        if (parent != null && isUnderRoot(parent)) {
            current = parent;
        }
        return readCurrentDirectory();
    }

    /**
     * Handle a tap on a row.
     * Returns true when the path is a folder and the browser moved into it.
     * Returns false for files, which the screen opens in a viewer.
     */
    public boolean userTappedEntry(String path) {
        File file = new File(path);
        if (!file.isDirectory()) {
            return false;
        }
        current = file;
        return true;
    }

    /** Current path, up availability and sorted rows. */
    public DirectoryState currentState() {
        return readCurrentDirectory();
    }

    /** Decide what a row tap means: enter a folder or open a file in a viewer. */
    public EntryAction onEntryClick(String path) {
        return userTappedEntry(path) ? EntryAction.OPEN_FOLDER : EntryAction.OPEN_VIEWER;
    }

    public String longPressMessage() {
        return "Read-only — no actions here";
    }

    private DirectoryState readCurrentDirectory() {
        // TODO: candidate for native/ (directory walk + sorting)
        List<Entry> entries = new ArrayList<>();
        File[] children = current.listFiles();
        if (children != null) {
            Arrays.sort(children, (a, b) -> {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            });
            for (File child : children) {
                boolean directory = child.isDirectory();
                long size = directory ? 0 : child.length();
                entries.add(new Entry(
                        child.getName(),
                        child.getAbsolutePath(),
                        directory ? "Folder" : FormatSizes.of(size),
                        directory,
                        size));
            }
        }
        return new DirectoryState(
                current.getAbsolutePath(),
                !isAtRoot(),
                entries);
    }

    private boolean isAtRoot() {
        return current.getAbsoluteFile().equals(root.getAbsoluteFile());
    }

    private boolean isUnderRoot(File file) {
        try {
            String rootPath = root.getCanonicalPath();
            String filePath = file.getCanonicalPath();
            return filePath.equals(rootPath) || filePath.startsWith(rootPath + File.separator);
        } catch (Exception e) {
            return false;
        }
    }
}
