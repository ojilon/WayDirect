package com.waydirect.logic;

import android.content.Context;

import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.PathRegistry;

/** Initialize native app paths and read the resolved private app root. */
public final class AppPaths {

    public static String root(Context context) {
        return PathRegistry.root(context);
    }

    public static void initAsync(Context context, Runnable onResolved) {
        NativeEngine.initAppPathsAsync(context, result -> onResolved.run());
    }

    private AppPaths() {}
}
