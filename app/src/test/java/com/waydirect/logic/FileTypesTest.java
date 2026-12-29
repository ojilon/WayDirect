package com.waydirect.logic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FileTypesTest {

    @Test
    public void classifiesKnownExtensions() {
        assertEquals(FileTypes.Kind.IMAGE, FileTypes.kindOf("/sdcard/photo.JPG"));
        assertEquals(FileTypes.Kind.VIDEO, FileTypes.kindOf("/sdcard/clip.mp4"));
        assertEquals(FileTypes.Kind.TEXT, FileTypes.kindOf("/sdcard/notes.json"));
        assertEquals(FileTypes.Kind.TEXT, FileTypes.kindOf("build.gradle"));
    }

    @Test
    public void fallsBackToDocument() {
        assertEquals(FileTypes.Kind.DOCUMENT, FileTypes.kindOf("/sdcard/archive.zip"));
        assertEquals(FileTypes.Kind.DOCUMENT, FileTypes.kindOf("/sdcard/no-extension"));
        assertEquals(FileTypes.Kind.DOCUMENT, FileTypes.kindOf(null));
    }
}
