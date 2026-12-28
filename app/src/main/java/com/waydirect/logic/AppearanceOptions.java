package com.waydirect.logic;

import android.content.Context;

/** Shared labels and actions for the theme + glass-blur drawer controls. */
public final class AppearanceOptions {

    public static String themeLabel(Context context) {
        return "Theme: " + ThemePrefs.currentLabel(context);
    }

    public static String themeButtonText(Context context) {
        return "Cycle theme (" + ThemePrefs.currentLabel(context) + ")";
    }

    public static String cycleTheme(Context context) {
        return ThemePrefs.cycle(context);
    }

    public static boolean isBlurSupported() {
        return GlassBlur.isSupported();
    }

    public static String blurLabel(Context context) {
        if (!GlassBlur.isSupported()) {
            return "Glass blur: N/A (API < 31)";
        }
        boolean enabled = ThemePrefs.isBlurEnabled(context);
        return enabled ? "Glass blur: On" : "Glass blur: Off";
    }

    public static String blurButtonText() {
        return GlassBlur.isSupported() ? "Toggle glass blur" : "Blur unavailable";
    }

    /** Toggle blur and return the toast message; returns null if unsupported. */
    public static String toggleBlur(Context context) {
        if (!GlassBlur.isSupported()) {
            return null;
        }
        boolean enabled = ThemePrefs.toggleBlur(context);
        return enabled ? "Glass blur on" : "Glass blur off";
    }

    private AppearanceOptions() {}
}
