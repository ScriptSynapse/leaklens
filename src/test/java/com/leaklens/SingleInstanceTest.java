package com.leaklens;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SingleInstanceTest {

    @TempDir
    private Path folder;

    @Test
    void letsOnlyOneCopyUseAFolder() throws Exception {
        SingleInstance first = SingleInstance.claim(folder).orElseThrow();
        assertTrue(SingleInstance.claim(folder).isEmpty());
        SingleInstance.claim(folder.resolve("other")).orElseThrow().close();

        first.close();
        SingleInstance.claim(folder).orElseThrow().close();
    }

    @Test
    void everySecondStartShowsTheFirstWindow() throws Exception {
        Semaphore shown = new Semaphore(0);
        try (SingleInstance first = SingleInstance.claim(folder).orElseThrow()) {
            first.onSecondStart(shown::release);

            for (int i = 0; i < 2; i++) {
                assertTrue(SingleInstance.askToShowWindow(folder));
                assertTrue(shown.tryAcquire(5, TimeUnit.SECONDS));
            }
        }
    }

    @Test
    void noticesThatNobodyAnswers() throws Exception {
        assertFalse(SingleInstance.askToShowWindow(folder));

        try (var files = Files.list(folder)) {
            assertTrue(files.findAny().isEmpty(), "the request is removed again");
        }
    }
}
