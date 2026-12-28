package com.waydirect.logic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ImageSamplingTest {

    @Test
    public void keepsSmallImagesUnscaled() {
        assertEquals(1, ImageSampling.sampleSize(800, 600, 2048));
    }

    @Test
    public void scalesDownLargeImagesByPowersOfTwo() {
        assertEquals(2, ImageSampling.sampleSize(4096, 3000, 2048));
        assertEquals(4, ImageSampling.sampleSize(8000, 6000, 2048));
    }

    @Test
    public void handlesInvalidMaxSide() {
        assertEquals(1, ImageSampling.sampleSize(4096, 3000, 0));
    }
}
