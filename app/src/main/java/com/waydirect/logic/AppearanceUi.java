package com.waydirect.logic;

import android.content.Context;

/** Shared appearance view-state for the option sidebars on each screen. */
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
        String label = AppearanceOptions.cycleTheme(context);
        return state(context, true, false, "Theme: " + label);
    }

    /** Toggle glass blur; toast explains why when unsupported. */
    public static State toggleBlur(Context context) {
        String message = AppearanceOptions.toggleBlur(context);
        if (message == null) {
            return state(context, false, false, "Blur needs Android 12+");
        }
        return state(context, false, true, message);
    }

    private static State state(Context context, boolean themeChanged,
                               boolean blurApplied, String toastMessage) {
        return new State(
                AppearanceOptions.themeLabel(context),
                AppearanceOptions.themeButtonText(context),
                AppearanceOptions.blurLabel(context),
                AppearanceOptions.blurButtonText(),
                themeChanged,
                blurApplied,
                toastMessage);
    }

    private AppearanceUi() {}
}
