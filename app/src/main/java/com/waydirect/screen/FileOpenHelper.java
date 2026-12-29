package com.waydirect.screen;

import android.content.Context; // Activity / Fragment context — needed to start the viewer Intent

import com.waydirect.logic.FileTypes;

/**
 * Single entry point: "user tapped a file" → correct viewer Activity.
 *
 * <p>Extension classification lives in {@link FileTypes}; this helper only
 * starts the matching Activity.
 */
public final class FileOpenHelper {

    private FileOpenHelper() {}

    public static void open(Context context, String path) {
        if (path == null || path.isEmpty()) return;

        switch (FileTypes.kindOf(path)) {
            case IMAGE -> ImageActivity.open(context, path);
            case VIDEO -> VideoActivity.open(context, path);
            case TEXT -> TextViewerActivity.open(context, path);
            case DOCUMENT -> DocumentActivity.open(context, path);
        }
    }
}
