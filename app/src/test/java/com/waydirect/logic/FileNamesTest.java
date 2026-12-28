package com.waydirect.logic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class FileNamesTest {

    @Test
    public void extractsFileName() {
        assertEquals("notes.txt", FileNames.of("/storage/emulated/0/notes.txt"));
        assertEquals("photo.jpg", FileNames.of("photo.jpg"));
        assertEquals("", FileNames.of(null));
    }

    @Test
    public void extractsParent() {
        assertEquals("/storage/emulated/0", FileNames.parent("/storage/emulated/0/notes.txt"));
        assertEquals("", FileNames.parent("notes.txt"));
        assertEquals("", FileNames.parent("/"));
        assertEquals("", FileNames.parent(null));
    }
}
