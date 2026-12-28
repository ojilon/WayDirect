package com.waydirect.screen;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FileItemTest {

    @Test
    public void holdsFields() {
        FileItem item = new FileItem("photo.jpg", "/sdcard/photo.jpg", "2.0 MB", false, 2_000_000);

        assertEquals("photo.jpg", item.name);
        assertEquals("/sdcard/photo.jpg", item.path);
        assertEquals("2.0 MB", item.details);
        assertFalse(item.directory);
        assertEquals(2_000_000L, item.sizeBytes);
    }

    @Test
    public void directoryFlag() {
        FileItem dir = new FileItem("DCIM", "/sdcard/DCIM", "Folder", true, 0);
        assertTrue(dir.directory);
        assertEquals(0L, dir.sizeBytes);
    }
}

