package com.leaklens.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.exception.ScanCancelledException;
import com.leaklens.model.Severity;
import com.leaklens.output.OutputFormat;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.CleanFiles;
import com.leaklens.service.SilentListener;

/** The time limits are many times longer than usual, so that a busy computer does not fail. */
class LargeProjectTest {

    private static final int FILES = 5_000;
    private static final int EVERY = 50;

    @TempDir
    private static Path project;

    @BeforeAll
    static void createProject() throws Exception {
        for (int i = 0; i < FILES; i++) {
            Path folder = project.resolve("module" + i % 7).resolve("part" + i % 97);
            Files.createDirectories(folder);
            // Some values are the same, so that the scores depend on several files.
            Files.writeString(folder.resolve("File" + i + ".java"), "class File" + i + " {\n"
                    + "    String title = \"Order " + i + "\";\n".repeat(20)
                    + (i % EVERY == 0 ? "    String password = \"sunflower-" + i % 700 + "\";\n" : "")
                    + "}\n");
        }
    }

    @Test
    void everyWayToScanGivesTheSameReport() throws Exception {
        CheckReport full = assertTimeout(Duration.ofSeconds(60), () -> check(Optional.empty()));
        assertEquals(FILES, full.coverage().filesExamined());
        assertEquals(FILES / EVERY, full.findings().size());

        CleanFiles first = CleanFiles.empty().orElseThrow();
        CheckReport filling = check(Optional.of(first));
        CleanFiles second = first.forNextScan();
        CheckReport incremental = check(Optional.of(second));

        assertEquals(0, first.reused());
        assertEquals(FILES - FILES / EVERY, second.reused());
        for (OutputFormat format : OutputFormat.values()) {
            String expected = format.write(full, Severity.MEDIUM);
            for (CheckReport other : List.of(check(Optional.empty()), filling, incremental)) {
                assertEquals(expected, format.write(other, Severity.MEDIUM));
            }
        }
    }

    @Test
    void stopsSoonAfterItIsCancelled() {
        CleanFiles files = CleanFiles.empty().orElseThrow();
        assertTimeout(Duration.ofSeconds(20), () -> {
            assertThrows(ScanCancelledException.class, () -> create().run(project,
                    new SilentListener() {
                        @Override
                        public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                            assertTrue(filesAnalysed <= 10, "it did not stop");
                            if (filesAnalysed == 10) {
                                Thread.currentThread().interrupt();
                            }
                        }
                    }, Optional.of(files)));
        });
        assertTrue(Thread.interrupted());
    }

    private static ProjectCheck create() {
        return new ProjectCheck(ScanOptions.defaults(), PathExclusions.NONE);
    }

    private static CheckReport check(Optional<CleanFiles> files) throws Exception {
        return create().run(project, new SilentListener(), files);
    }
}
