package com.leaklens.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.model.DiscoveryResult;
import com.leaklens.model.SkipReason;
import com.leaklens.model.SkippedPath;
import com.leaklens.model.SourceFile;

class FileDiscoveryEngineTest {

    private static final DiscoveryListener NO_PROGRESS = (count, path) -> { };

    @TempDir
    private Path workspace;

    /** File systems list a folder in different orders, but reports should not differ. */
    @Test
    void listsEverythingInTheOrderOfItsName(@TempDir Path folder) throws Exception {
        for (int i = 0; i < 60; i++) {
            Files.writeString(folder.resolve("n" + i * 7919 % 1000 + ".yml"), "a: b");
            Files.writeString(folder.resolve("n" + i * 7919 % 1000 + ".unknown"), "a: b");
        }
        DiscoveryResult result = new FileDiscoveryEngine(ScanOptions.defaults())
                .discover(folder, (number, path) -> { });

        List<String> files = result.files().stream().map(SourceFile::relativePath).toList();
        List<String> skipped = result.skipped().stream().map(SkippedPath::relativePath).toList();
        assertEquals(60, files.size());
        assertEquals(files.stream().sorted().toList(), files);
        assertEquals(60, skipped.size());
        assertEquals(skipped.stream().sorted().toList(), skipped);
    }

    @Test
    void findsSupportedFilesInNestedFolders() throws Exception {
        write("App.java", "class App {}");
        write("config/app.yml", "port: 80");
        write(".env.local", "MODE=dev");
        write("logo.png", "not scanned");

        DiscoveryResult result = discover(ScanOptions.defaults());

        assertEquals(Set.of("App.java", "config/app.yml", ".env.local"), foundPaths(result));
        assertEquals(Map.of("logo.png", SkipReason.UNSUPPORTED_TYPE), skippedPaths(result));
        assertEquals(List.of("env", "java", "yml"), List.copyOf(result.countByExtension().keySet()));
        assertEquals(1, result.countBySkipReason().get(SkipReason.UNSUPPORTED_TYPE));
        assertEquals(28, result.totalBytes());
    }

    @Test
    void doesNotEnterExcludedFolders() throws Exception {
        write("src/App.java", "class App {}");
        write("web/node_modules/lib/index.js", "lib()");

        DiscoveryResult result = discover(ScanOptions.defaults());

        assertEquals(Set.of("src/App.java"), foundPaths(result));
        assertEquals(Map.of("web/node_modules", SkipReason.EXCLUDED_DIRECTORY), skippedPaths(result));
    }

    @Test
    void searchesTheSelectedFolderEvenIfItsNameIsExcluded() throws Exception {
        write("build/App.java", "class App {}");

        DiscoveryResult result = new FileDiscoveryEngine(ScanOptions.defaults())
                .discover(workspace.resolve("build"), NO_PROGRESS);

        assertEquals(Set.of("App.java"), foundPaths(result));
    }

    @Test
    void acceptsFilesUpToAndIncludingTheSizeLimit() throws Exception {
        write("exact.txt", "12345");
        write("over.txt", "123456");

        DiscoveryResult result = discover(new ScanOptions(Set.of("txt"), Set.of(), 5));

        assertEquals(Set.of("exact.txt"), foundPaths(result));
        assertEquals(Map.of("over.txt", SkipReason.TOO_LARGE), skippedPaths(result));
    }

    @Test
    void skipsBinaryContentButKeepsUtf16Text() throws Exception {
        Files.write(workspace.resolve("disguised.txt"), new byte[] {'M', 'Z', 0, 1});
        // Java's UTF_16 charset writes the two-byte marker at the start.
        Files.write(workspace.resolve("utf16.txt"), "MODE=dev".getBytes(StandardCharsets.UTF_16));
        write("empty.txt", "");

        DiscoveryResult result = discover(ScanOptions.defaults());

        assertEquals(Set.of("utf16.txt", "empty.txt"), foundPaths(result));
        assertEquals(Map.of("disguised.txt", SkipReason.BINARY_CONTENT), skippedPaths(result));
    }

    @Test
    void continuesAfterAnUnreadableFile() throws Exception {
        write("locked.txt", "a");
        write("open.txt", "b");
        FileRule failsForLockedFile = (file, attributes) -> {
            if (file.endsWith("locked.txt")) {
                throw new IOException("access denied");
            }
            return Optional.empty();
        };

        DiscoveryResult result = new FileDiscoveryEngine(ScanOptions.defaults(),
                List.of(failsForLockedFile)).discover(workspace, NO_PROGRESS);

        assertEquals(Set.of("open.txt"), foundPaths(result));
        assertEquals(Map.of("locked.txt", SkipReason.UNREADABLE), skippedPaths(result));
    }

    /** Junctions are used because Windows lets any user create them, unlike symbolic links. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void neverFollowsJunctionsOutOfTheProjectOrInALoop() throws Exception {
        write("project/App.java", "class App {}");
        write("outside/private.txt", "must not be found");
        Path project = workspace.resolve("project");
        createJunction(project.resolve("escape"), workspace.resolve("outside"));
        createJunction(project.resolve("loop"), project);

        DiscoveryResult result =
                new FileDiscoveryEngine(ScanOptions.defaults()).discover(project, NO_PROGRESS);

        assertEquals(Set.of("App.java"), foundPaths(result));
        assertEquals(Map.of("escape", SkipReason.LINK, "loop", SkipReason.LINK), skippedPaths(result));
    }

    @Test
    void reportsProgressForEveryFile() throws Exception {
        write("a.txt", "a");
        write("b.png", "b");
        List<Integer> counts = new ArrayList<>();

        new FileDiscoveryEngine(ScanOptions.defaults())
                .discover(workspace, (count, path) -> counts.add(count));

        assertEquals(List.of(1, 2), counts);
    }

    @Test
    void stopsWhenInterrupted() throws Exception {
        write("a.txt", "a");
        write("b.txt", "b");
        List<String> examined = new ArrayList<>();
        try {
            assertThrows(ScanCancelledException.class,
                    () -> new FileDiscoveryEngine(ScanOptions.defaults()).discover(workspace,
                            (count, path) -> {
                                examined.add(path);
                                Thread.currentThread().interrupt();
                            }));
        } finally {
            // Clears the flag, so that it was set and later tests are not affected.
            assertTrue(Thread.interrupted());
        }
        assertEquals(1, examined.size());
    }

    @Test
    void rejectsAMissingFolder() {
        assertThrows(InvalidDirectoryException.class,
                () -> new FileDiscoveryEngine(ScanOptions.defaults())
                        .discover(workspace.resolve("missing"), NO_PROGRESS));
    }

    private DiscoveryResult discover(ScanOptions options) throws Exception {
        return new FileDiscoveryEngine(options).discover(workspace, NO_PROGRESS);
    }

    private void write(String relativePath, String content) throws IOException {
        Path file = workspace.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private static Set<String> foundPaths(DiscoveryResult result) {
        return result.files().stream().map(SourceFile::relativePath).collect(Collectors.toSet());
    }

    private static Map<String, SkipReason> skippedPaths(DiscoveryResult result) {
        return result.skipped().stream()
                .collect(Collectors.toMap(SkippedPath::relativePath, SkippedPath::reason));
    }

    private static void createJunction(Path link, Path target) throws Exception {
        Process process = new ProcessBuilder("cmd", "/c", "mklink", "/J",
                link.toString(), target.toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        assertEquals(0, process.waitFor(), "Could not create the test junction");
    }
}
