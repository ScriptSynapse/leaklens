package com.leaklens.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WindowStateStoreTest {

    @TempDir
    private Path folder;

    @Test
    void remembersTheWindow() {
        Path file = folder.resolve("window.properties");
        WindowState state = new WindowState(-900.5, 20, 1300, 800, true);

        new WindowStateStore(file).save(state);

        assertEquals(Optional.of(state), new WindowStateStore(file).load());
    }

    @Test
    void ignoresAMissingOrDamagedFile() throws Exception {
        Path file = folder.resolve("window.properties");
        assertTrue(new WindowStateStore(file).load().isEmpty());

        for (String content : new String[] {"", "x=1", "x=\\u00zz",
                "x=1\ny=1\nwidth=NaN\nheight=5", "x=1\ny=1\nwidth=-4\nheight=5"}) {
            Files.writeString(file, content);
            assertTrue(new WindowStateStore(file).load().isEmpty(), content);
        }
    }

    @Test
    void neverFailsWhenTheFolderIsMissing() {
        new WindowStateStore(folder.resolve("missing/window.properties"))
                .save(new WindowState(0, 0, 100, 100, false));
    }
}
