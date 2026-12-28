package com.waydirect.logic;

/** Pure Java downsample factor calculation for image decoding. */
public final class ImageSampling {

    /** Power-of-two sample size that keeps both sides within {@code maxSide}. */
    public static int sampleSize(int width, int height, int maxSide) {
        if (maxSide <= 0) return 1;
        int sample = 1;
        while (width / sample > maxSide || height / sample > maxSide) {
            sample *= 2;
        }
        return sample;
    }

    private ImageSampling() {}
}
