package com.leaklens.project;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.CleanFiles;
import com.leaklens.service.SilentListener;

/**
 * Measures how long scans take. It is not a part of the usual tests, because its name does not
 * end in "Test". Run it with: mvn test -Dtest=ScanBenchmark
 */
class ScanBenchmark {

    private static final int FILES = 20_000;
    private static final int LINES = 120;
    private static final int RUNS = 5;
    private static final String[] WORDS = ("user order invoice service client config token value "
            + "name total price update delete create index cache buffer reader writer").split(" ");

    @TempDir
    private Path project;
    private long bytes;

    @Test
    void measure() throws Exception {
        createProject();
        System.out.printf("%,d files, %,d MB, %d processors%n", FILES, bytes / 1_000_000,
                Runtime.getRuntime().availableProcessors());
        CleanFiles files = CleanFiles.empty().orElseThrow();
        check(Optional.of(files));
        report("Full scan", () -> check(Optional.empty()));
        report("Incremental scan, nothing changed",
                () -> check(Optional.of(files.forNextScan())));
    }

    /** Shows the middle one of several runs, because single ones vary. */
    private static void report(String name, Callable<CheckReport> scan) throws Exception {
        long[] times = new long[RUNS];
        for (int i = 0; i < RUNS; i++) {
            long start = System.nanoTime();
            assertEquals(FILES, scan.call().coverage().filesExamined());
            times[i] = System.nanoTime() - start;
        }
        Arrays.sort(times);
        System.out.printf("%-34s %,6d ms (from %,d to %,d)%n", name,
                Duration.ofNanos(times[RUNS / 2]).toMillis(), Duration.ofNanos(times[0]).toMillis(),
                Duration.ofNanos(times[RUNS - 1]).toMillis());
    }

    private CheckReport check(Optional<CleanFiles> files) throws Exception {
        return new ProjectCheck(ScanOptions.defaults(), PathExclusions.NONE)
                .run(project, new SilentListener(), files);
    }

    private void createProject() throws Exception {
        Random random = new Random(1); // Always the same project.
        for (int i = 0; i < FILES; i++) {
            Path folder = Files.createDirectories(project.resolve("module" + i / 2_000)
                    .resolve("part" + i / 100));
            StringBuilder text = new StringBuilder();
            for (int line = 0; line < LINES; line++) {
                text.append("    String ").append(word(random)).append(" = ").append(word(random))
                        .append(".find(").append(word(random)).append(", \"").append(word(random))
                        .append(' ').append(word(random)).append("\");\n");
            }
            if (i % 500 == 0) {
                text.append("password = \"sunflower-").append(i).append("\";\n");
            }
            Files.writeString(folder.resolve("File" + i + ".java"), text);
            bytes += text.length();
        }
    }

    private static String word(Random random) {
        return WORDS[random.nextInt(WORDS.length)];
    }
}
