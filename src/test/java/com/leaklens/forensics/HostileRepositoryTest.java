package com.leaklens.forensics;

import static com.leaklens.SyntheticRepository.git;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.DeflaterOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.git.HistoryLimits;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.Investigation;
import com.leaklens.model.ScanResult;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.ScanListener;
import com.leaklens.service.ScanService;

/**
 * Repositories of a few kilobytes that try to use up the memory or time of the computer. The
 * folders are written directly into the repository, because no real project could contain them.
 */
class HostileRepositoryTest {

    private static final String FILE = "100644";
    private static final String LINK = "120000";
    private static final String FOLDER = "40000";
    private static final String SUBMODULE = "160000";
    private static final String CONFIG = "db.password=" + SyntheticSecrets.RANDOM_TEXT + "\n";
    private static final Duration PATIENCE = Duration.ofSeconds(60);

    /** One name in a folder of the repository. */
    private record Item(String mode, String name, String hash) {
    }

    private final SourceAnalyzer analyzer =
            new SourceAnalyzer(DetectionEngine.createDefault(), new Fingerprinter(new byte[] {1}));

    @TempDir
    private Path project;

    @BeforeEach
    void createRepository() throws Exception {
        project = project.toRealPath();
        git(project, "init", "-q", "-b", "main");
    }

    /** Ten folders with ten folders each, ten levels deep, are ten thousand million files. */
    @Test
    void refusesFoldersThatMultiply() throws Exception {
        for (String extension : List.of(".properties", ".png")) {
            String blob = blob(CONFIG);
            String folder = folder(IntStream.range(0, 10)
                    .mapToObj(i -> new Item(FILE, "f" + i + extension, blob)).toList());
            for (int level = 1; level < 10; level++) {
                String inner = folder;
                folder = folder(IntStream.range(0, 10)
                        .mapToObj(i -> new Item(FOLDER, "d" + i, inner)).toList());
            }
            commit(folder);

            assertTrue(refusal().getMessage().contains("more file changes"));
        }
    }

    @Test
    void refusesFoldersThatNeverEnd() throws Exception {
        String folder = folder(List.of(new Item(FILE, "a.properties", blob(CONFIG))));
        for (int level = 0; level < 101; level++) {
            folder = folder(List.of(new Item(FOLDER, "d", folder)));
        }
        commit(folder);

        assertTrue(refusal().getMessage().contains("inside each other"));
    }

    /** The end of a long path decides whether a file is examined, so it must not be cut off. */
    @Test
    void findsCredentialsBehindVeryLongPaths() throws Exception {
        String folder = folder(List.of(new Item(FILE, "a.properties", blob(CONFIG))));
        for (int level = 0; level < 10; level++) {
            folder = folder(List.of(new Item(FOLDER, "d".repeat(200), folder)));
        }
        commit(folder);

        String path = only(investigate()).events().getFirst().relativePath();

        assertTrue(path.startsWith("ddd") && path.endsWith("..."), "shows that it is incomplete");
        assertTrue(path.length() < 1_100);
    }

    /** A name can stand for a file first, then for a folder, a link or another repository. */
    @Test
    void followsNamesThatChangeTheirKind() throws Exception {
        String blob = blob(CONFIG);
        String inside = folder(List.of(new Item(FILE, "b.properties", blob)));
        commit(folder(List.of(new Item(FILE, "a.properties", blob))));
        commit(folder(List.of(new Item(FOLDER, "a.properties", inside))));
        commit(folder(List.of(new Item(LINK, "a.properties", blob))));
        commit(folder(List.of(new Item(FILE, "a.properties", blob))));
        commit(folder(List.of(new Item(SUBMODULE, "a.properties", "1".repeat(40)))));

        assertEquals(List.of("INTRODUCED a.properties", "MOVED a.properties/b.properties",
                "REMOVED a.properties/b.properties", "REINTRODUCED a.properties",
                "REMOVED a.properties"),
                only(investigate()).events().stream()
                        .map(event -> event.kind() + " " + event.relativePath()).toList());
    }

    /** Names that would lead out of the project are only text. Nothing is ever written to them. */
    @Test
    void treatsDangerousPathsAsText() throws Exception {
        String blob = blob(CONFIG);
        String outside = folder(List.of(new Item(FILE, "escape.properties", blob)));
        commit(folder(List.of(new Item(FOLDER, "..", outside),
                new Item(FILE, "C:\\Windows\\a.properties", blob))));

        assertEquals(List.of("../escape.properties", "C:\\Windows\\a.properties"),
                only(investigate()).events().stream().map(event -> event.relativePath()).toList());
        assertTrue(Files.notExists(project.resolveSibling("escape.properties")));
    }

    /** The time must grow with the number of credentials, and not with its square. */
    @Test
    void handlesAFileFullOfCredentials() throws Exception {
        String many = IntStream.range(0, 20_000).mapToObj(i -> "password=sunflower-" + i + "\n")
                .collect(Collectors.joining());
        commit(folder(List.of(new Item(FILE, "a.properties", blob(many)))));

        assertEquals(20_000, investigate().timelines().size());
    }

    @Test
    void refusesTooManyBranchesWithTooManyCredentials() throws Exception {
        String many = IntStream.range(0, 200).mapToObj(i -> "password=sunflower-" + i + "\n")
                .collect(Collectors.joining());
        commit(folder(List.of(new Item(FILE, "a.properties", blob(many)))));
        String head = git(project, "rev-parse", "HEAD");
        Files.writeString(project.resolve(".git/packed-refs"), IntStream.range(0, 6_000)
                .mapToObj(i -> head + " refs/heads/b" + i + "\n").collect(Collectors.joining()));

        assertTrue(refusal().getMessage().contains("more branches"));
    }

    private Investigation investigate() {
        return assertTimeoutPreemptively(PATIENCE, () -> {
            ScanResult scan = new ScanService(ScanOptions.defaults(), analyzer)
                    .scan(project, new ScanListener() {
                        @Override
                        public void onDiscovery(int filesExamined) {
                            // Not needed here.
                        }

                        @Override
                        public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                            // Not needed here.
                        }
                    });
            return new HistoryInvestigator(analyzer, ScanOptions.defaults(),
                    HistoryLimits.defaults()).investigate(scan, Map.of(), (finished, total) -> { });
        });
    }

    private GitHistoryException refusal() {
        return assertThrows(GitHistoryException.class, this::investigate);
    }

    private static ExposureTimeline only(Investigation investigation) {
        assertEquals(1, investigation.timelines().size());
        return investigation.timelines().getFirst();
    }

    private String blob(String text) throws Exception {
        return hash("blob", text.getBytes(StandardCharsets.UTF_8));
    }

    private String folder(List<Item> items) throws Exception {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        for (Item item : items) {
            content.writeBytes((item.mode() + " " + item.name() + "\0")
                    .getBytes(StandardCharsets.UTF_8));
            content.writeBytes(HexFormat.of().parseHex(item.hash()));
        }
        return hash("tree", content.toByteArray());
    }

    /** Writes an object as Git stores it. Git itself would refuse the dangerous names. */
    private String hash(String type, byte[] content) throws Exception {
        ByteArrayOutputStream object = new ByteArrayOutputStream();
        object.writeBytes((type + " " + content.length + "\0").getBytes(StandardCharsets.UTF_8));
        object.writeBytes(content);
        String hash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-1").digest(object.toByteArray()));
        Path file = project.resolve(
                ".git/objects/" + hash.substring(0, 2) + "/" + hash.substring(2));
        Files.createDirectories(file.getParent());
        try (OutputStream output = new DeflaterOutputStream(Files.newOutputStream(file))) {
            object.writeTo(output);
        }
        return hash;
    }

    private void commit(String folder) throws Exception {
        boolean first = Files.notExists(project.resolve(".git/refs/heads/main"));
        String commit = first ? git(project, "commit-tree", "-m", "x", folder)
                : git(project, "commit-tree", "-m", "x", "-p", "main", folder);
        git(project, "update-ref", "refs/heads/main", commit);
    }
}
