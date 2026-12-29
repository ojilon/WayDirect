package com.waydirect.logic;

import android.content.Context;

/** Shared appearance labels, actions and view-state for option sidebars. */
public final class AppearanceUi {

    public static final class State {
        public final String themeLabel;
        public final String themeButtonText;
        public final String blurLabel;
        public final String blurButtonText;
        public final boolean themeChanged;
        public final boolean blurApplied;
        public final String toastMessage;

        State(String themeLabel, String themeButtonText, String blurLabel,
              String blurButtonText, boolean themeChanged, boolean blurApplied,
              String toastMessage) {
            this.themeLabel = themeLabel;
            this.themeButtonText = themeButtonText;
            this.blurLabel = blurLabel;
            this.blurButtonText = blurButtonText;
            this.themeChanged = themeChanged;
            this.blurApplied = blurApplied;
            this.toastMessage = toastMessage;
        }
    }

    /** Labels for screen start; blur should be applied to the sidebar view. */
    public static State initial(Context context) {
        return state(context, false, true, null);
    }

    /** Cycle the theme and return refreshed labels plus the toast message. */
    public static State cycleTheme(Context context) {
        String label = ThemePrefs.cycle(context);
        return state(context, true, false, "Theme: " + label);
    }

    /** Toggle glass blur; toast explains why when unsupported. */
    public static State toggleBlur(Context context) {
        String message;
        if (!GlassBlur.isSupported()) {
            message = null;
        } else {
            boolean enabled = ThemePrefs.toggleBlur(context);
            message = enabled ? "Glass blur on" : "Glass blur off";
        }
        if (message == null) {
            return state(context, false, false, "Blur needs Android 12+");
        }
        return state(context, false, true, message);
    }

    public static String themeLabel(Context context) {
        return "Theme: " + ThemePrefs.currentLabel(context);
    }

    private static String themeButtonText(Context context) {
        return "Cycle theme (" + ThemePrefs.currentLabel(context) + ")";
    }

    private static String blurLabel(Context context) {
        if (!GlassBlur.isSupported()) {
            return "Glass blur: N/A (API < 31)";
        }
        boolean enabled = ThemePrefs.isBlurEnabled(context);
        return enabled ? "Glass blur: On" : "Glass blur: Off";
    }

    private static String blurButtonText() {
        return GlassBlur.isSupported() ? "Toggle glass blur" : "Blur unavailable";
    }

    private static State state(Context context, boolean themeChanged,
                               boolean blurApplied, String toastMessage) {
        return new State(
                themeLabel(context),
                themeButtonText(context),
                blurLabel(context),
                blurButtonText(),
                themeChanged,
                blurApplied,
                toastMessage);
    }

    private AppearanceUi() {}
}
