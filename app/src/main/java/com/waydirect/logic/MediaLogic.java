package com.waydirect.logic;

import java.io.File;

/** Status text and file helpers shared by the image and video viewer screens. */
public final class MediaLogic {

    public static final int MAX_IMAGE_SIDE = 2048;

    public static String missingImagePathToast() {
        return "No image path";
    }

    public static String missingVideoPathToast() {
        return "No video path";
    }

    public static String imageLoadError(String path) {
        return "Could not load image\n" + path;
    }

    public static String videoMissingError(String path) {
        return "File not found\n" + path;
    }

    public static String videoPlayError(String path) {
        return "Cannot play this video\n" + path;
    }

    public static int imageSampleSize(int width, int height) {
        // TODO: candidate for native/ (image decode + downsample could move to a C++ decoder)
        return ImageSampling.sampleSize(width, height, MAX_IMAGE_SIDE);
    }

    public static boolean fileExists(String path) {
        return path != null && new File(path).exists();
    }

    private MediaLogic() {}
}
