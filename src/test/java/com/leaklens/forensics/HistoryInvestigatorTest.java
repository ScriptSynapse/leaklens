package com.leaklens.forensics;

import static com.leaklens.SyntheticRepository.DELETED;
import static com.leaklens.SyntheticRepository.git;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.KnownCredential;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.LeakLensException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.git.HistoryLimits;
import com.leaklens.model.CredentialType;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureEventKind;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.Finding;
import com.leaklens.model.HistoryGap;
import com.leaklens.model.Investigation;
import com.leaklens.model.RefExposure;
import com.leaklens.model.ScanResult;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.ScanListener;
import com.leaklens.service.ScanService;

/** Investigates repositories whose complete history is known. */
class HistoryInvestigatorTest {

    private static final String SECRET = SyntheticSecrets.RANDOM_TEXT;
    private static final String OTHER = new StringBuilder(SECRET).reverse().toString();
    private static final String CONFIG = "db.password=" + SECRET + "\n";
    private static final String CLEAN = "db.host=localhost\n";

    private final Fingerprinter fingerprinter = new Fingerprinter(new byte[] {1, 2, 3});
    private final SourceAnalyzer analyzer =
            new SourceAnalyzer(DetectionEngine.createDefault(), fingerprinter);

    private Map<String, KnownCredential> known = Map.of();

    @TempDir
    private Path folder;
    private Path project;
    private SyntheticRepository repository;

    @BeforeEach
    void startRepository() throws Exception {
        folder = folder.toRealPath();
        project = folder.resolve("project");
        repository = new SyntheticRepository(project);
    }

    @Test
    void replaysSeveralCommitsAndFiles() throws Exception {
        repository.commit("main", "readme.txt", "hello\n");
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "app.properties", "# changed\n" + CONFIG);
        repository.commit("main", "settings.py", "password = \"" + SECRET + "\"\n");
        repository.commit("main", "readme.txt", "still there\n");
        List<String> hashes = repository.create();

        ExposureTimeline timeline = only(investigate());

        assertEquals(List.of("INTRODUCED app.properties:1", "CHANGED app.properties:2",
                "COPIED settings.py:1"), describe(timeline));
        assertEquals(List.of(hashes.get(2), hashes.get(3), hashes.get(4)),
                timeline.events().stream().map(event -> event.commit().hash()).toList());
        assertEquals(4, timeline.commits(), "the last commit still contains it");
        assertEquals(hashes.get(5), timeline.lastSeenIn().orElseThrow().hash());
        assertEquals(2, timeline.current().size());
        ExposureEvent first = timeline.firstSeen().orElseThrow();
        assertEquals("Test Author", first.commit().authorName());
        assertEquals("author@example.invalid", first.commit().authorEmail());
        assertEquals(Instant.ofEpochSecond(1_700_007_200L), first.commit().authoredAt().orElseThrow());
        verifyEvidence(timeline, SECRET);
    }

    @Test
    void separatesCurrentFilesFromHistory() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "app.properties", CLEAN);
        repository.commit("main", "readme.txt", "clean now\n");
        List<String> hashes = repository.create();

        Investigation investigation = investigate();
        ExposureTimeline timeline = only(investigation);

        assertEquals(List.of("INTRODUCED app.properties:1", "REMOVED app.properties:0"),
                describe(timeline));
        assertFalse(timeline.inCurrentFiles());
        assertTrue(timeline.inHistory());
        assertEquals(1, timeline.commits());
        assertEquals(hashes.get(1), timeline.lastSeenIn().orElseThrow().hash());
        assertEquals(List.of("main false"), refs(timeline));
        assertTrue(investigation.complete());
        verifyEvidence(timeline, SECRET);
    }

    @Test
    void noticesReturnAfterRemoval() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "app.properties", DELETED);
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "app.properties", DELETED);
        repository.commit("main", "other.properties", CONFIG);
        repository.create();

        ExposureTimeline timeline = only(investigate());

        assertEquals(List.of("INTRODUCED app.properties:1", "REMOVED app.properties:0",
                "REINTRODUCED app.properties:1", "REMOVED app.properties:0",
                "REINTRODUCED other.properties:1"), describe(timeline));
        assertEquals(3, timeline.commits());
        verifyEvidence(timeline, SECRET);
    }

    @Test
    void recognisesMovesWithinOneCommit() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "app.properties", DELETED, "conf/app.yml",
                "db:\n  password: " + SECRET + "\n");
        repository.create();

        ExposureTimeline timeline = only(investigate());

        assertEquals(List.of("INTRODUCED app.properties:1", "MOVED conf/app.yml:2"),
                describe(timeline));
        assertEquals("app.properties", timeline.events().getLast().previousPath());
        verifyEvidence(timeline, SECRET);
    }

    @Test
    void followsBranchesTagsAndMerges() throws Exception {
        repository.commit("main", "readme.txt", "hello\n");
        repository.branch("feature", "main");
        repository.branch("clean", "main");
        repository.commit("feature", "app.properties", CONFIG);
        repository.tag("v1", "feature");
        repository.commit("main", "readme.txt", "changed\n");
        repository.merge("main", "feature", "app.properties", CONFIG);
        repository.branch("fix", "main");
        repository.commit("fix", "app.properties", CLEAN);
        repository.commit("main", "readme.txt", "again\n");
        repository.merge("main", "fix", "app.properties", CLEAN);
        repository.create();

        ExposureTimeline timeline = only(investigate());

        assertEquals(List.of("INTRODUCED app.properties:1", "MERGED app.properties:1",
                "REMOVED app.properties:0", "MERGED_REMOVAL app.properties:0"), describe(timeline));
        assertEquals(List.of("feature true", "fix false", "main false", "v1 true"), refs(timeline));
        assertEquals(3, timeline.commits());
        verifyEvidence(timeline, SECRET);
    }

    @Test
    void keepsIndependentAppearancesApart() throws Exception {
        repository.commit("main", "readme.txt", "hello\n");
        repository.branch("other", "main");
        repository.commit("main", "a.properties", CONFIG);
        repository.commit("other", "b.properties", CONFIG);
        repository.create();

        ExposureTimeline timeline = only(investigate());

        assertEquals(2, timeline.events().stream()
                .filter(event -> event.kind() == ExposureEventKind.INTRODUCED).count());
        assertEquals(2, timeline.commits());
    }

    @Test
    void seesRotationAsADifferentCredential() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "app.properties", "db.password=" + OTHER + "\n");
        repository.create();

        Investigation investigation = investigate();

        ExposureTimeline old = find(investigation, SECRET);
        ExposureTimeline replacement = find(investigation, OTHER);
        assertFalse(old.inCurrentFiles());
        assertTrue(old.inHistory());
        assertTrue(replacement.inCurrentFiles());
        assertEquals(List.of("INTRODUCED app.properties:1"), describe(replacement));
        verifyEvidence(old, SECRET);
        verifyEvidence(replacement, OTHER);
    }

    @Test
    void matchesTheValueAndNotItsName() throws Exception {
        String similar = SECRET.substring(0, SECRET.length() - 1) + "Z";
        repository.commit("main", "a.properties", "db.password=" + SECRET + "\nmail.password="
                + SECRET + "\nadmin.secret=" + similar + "\n");
        repository.commit("main", "b.py", "smtp_token = '" + SECRET + "'\n");
        repository.create();

        Investigation investigation = investigate();

        assertEquals(2, investigation.timelines().size());
        ExposureTimeline timeline = find(investigation, SECRET);
        assertEquals(List.of("INTRODUCED a.properties:1", "COPIED b.py:1"), describe(timeline));
        assertEquals(2, timeline.events().getFirst().occurrences());
        assertEquals(1, find(investigation, similar).events().size());
        assertNotEquals(timeline.fingerprint(), find(investigation, similar).fingerprint());
    }

    /** A harmless name hides a password from detection, but not from a comparison of values. */
    @Test
    void recognisesAValueUnderAHarmlessName() throws Exception {
        String plain = "correct-horse-7";
        repository.commit("main", "a.properties", "db.password=" + plain + "\n");
        repository.commit("main", "a.properties", "banner.label=" + plain + "\n");
        repository.create();

        ExposureTimeline timeline = only(investigate());

        assertEquals(List.of("INTRODUCED a.properties:1", "CHANGED a.properties:1"),
                describe(timeline));
        assertFalse(timeline.events().getFirst().byValue());
        assertTrue(timeline.events().getLast().byValue());
        assertTrue(timeline.current().getFirst().byValue(), "it is still in the current file");
        verifyEvidence(timeline, plain);
    }

    @Test
    void recognisesCredentialsFromEarlierInvestigations() throws Exception {
        repository.commit("main", "a.properties", "banner.label=correct-horse-7\n");
        repository.create();
        assertTrue(investigate().timelines().isEmpty());

        known = Map.of(fingerprinter.fingerprint("correct-horse-7"),
                new KnownCredential(CredentialType.PASSWORD, Finding.MASK));

        assertEquals(CredentialType.PASSWORD, only(investigate()).type());
    }

    @Test
    void includesFilesThatWereNeverCommitted() throws Exception {
        repository.commit("main", "readme.txt", "hello\n");
        repository.create();
        Files.writeString(project.resolve("local.properties"), CONFIG);

        ExposureTimeline timeline = only(investigate());

        assertTrue(timeline.inCurrentFiles());
        assertFalse(timeline.inHistory());
        assertEquals(Optional.empty(), timeline.firstSeen());
    }

    @Test
    void ignoresObjectsNothingPointsTo() throws Exception {
        repository.commit("main", "readme.txt", "hello\n");
        repository.commit("main", "app.properties", CONFIG);
        List<String> hashes = repository.create();
        git(project, "reset", "-q", "--hard", hashes.get(1));

        assertEquals("commit", git(project, "cat-file", "-t", hashes.get(2)));
        assertTrue(investigate().timelines().isEmpty());
    }

    @Test
    void survivesMissingCommitDetails() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        List<String> hashes = repository.create();
        String tree = git(project, "rev-parse", hashes.get(1) + "^{tree}");
        String commit = new String(git(project, ("tree " + tree + "\n\nno author\n")
                .getBytes(StandardCharsets.UTF_8), "hash-object", "-t", "commit", "-w", "--stdin",
                "--literally"), StandardCharsets.UTF_8).strip();
        Files.writeString(project.resolve(".git/refs/heads/odd"), commit + "\n");

        ExposureTimeline timeline = only(investigate());

        ExposureEvent odd = timeline.events().stream()
                .filter(event -> event.commit().hash().equals(commit)).findFirst().orElseThrow();
        assertEquals(ExposureEventKind.INTRODUCED, odd.kind());
        assertEquals("", odd.commit().authorName());
        assertTrue(odd.commit().authoredAt().isEmpty());
        assertTrue(odd.commit().committedAt().isEmpty());
    }

    @Test
    void doesNotCallTheEdgeOfAShallowCloneTheBeginning() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "readme.txt", "one\n");
        repository.commit("main", "readme.txt", "two\n");
        repository.create();
        Path clone = folder.resolve("clone");
        git(folder, "clone", "-q", "--depth", "2", project.toUri().toString(), "clone");
        project = clone;

        Investigation investigation = investigate();

        assertEquals(List.of("ALREADY_PRESENT app.properties:1"), describe(only(investigation)));
        assertEquals(2, investigation.commits());
        assertEquals(1, investigation.gaps().get(HistoryGap.SHALLOW));
        assertFalse(investigation.complete());
    }

    @Test
    void reportsEveryLimitItReaches() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "readme.txt", "one\n");
        repository.commit("main", "readme.txt", "two\n");
        repository.create();

        Investigation few = investigate(ScanOptions.defaults(),
                new HistoryLimits(2, 100, 1_000_000, Duration.ofMinutes(1)));
        assertEquals(List.of("ALREADY_PRESENT app.properties:1"), describe(only(few)));
        assertEquals(1, few.gaps().get(HistoryGap.TOO_MANY_COMMITS));

        Investigation small = investigate(ScanOptions.defaults(),
                new HistoryLimits(100, 100, 5, Duration.ofMinutes(1)));
        assertTrue(small.gaps().containsKey(HistoryGap.TOO_MUCH_DATA));

        assertThrows(GitHistoryException.class, () -> investigate(ScanOptions.defaults(),
                new HistoryLimits(100, 2, 1_000_000, Duration.ofMinutes(1))));
        GitHistoryException slow = assertThrows(GitHistoryException.class,
                () -> investigate(ScanOptions.defaults(),
                        new HistoryLimits(100, 100, 1_000_000, Duration.ofNanos(1))));
        assertTrue(slow.getMessage().contains("too long"));
    }

    /** A file that grows past the limit still has its secret, so it must not count as removed. */
    @Test
    void neverCallsAnUncheckedFileRemoved() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "app.properties", "# " + "x".repeat(2_000) + "\n" + CONFIG);
        repository.create();
        ScanOptions options = new ScanOptions(ScanOptions.defaults().extensions(),
                ScanOptions.defaults().excludedDirectories(), 1_000);

        Investigation investigation = investigate(options, HistoryLimits.defaults());

        assertEquals(List.of("INTRODUCED app.properties:1", "UNCHECKED app.properties:1"),
                describe(only(investigation)));
        assertEquals(1, investigation.gaps().get(HistoryGap.FILE_TOO_LARGE));
        assertEquals(1, investigation.gaps().get(HistoryGap.CURRENT_FILE_NOT_READ));
    }

    @Test
    void reportsMissingAndDamagedFileVersions() throws Exception {
        for (int i = 0; i < 6; i++) {
            repository.commit("main", "file" + i + ".properties", "db.password=" + SECRET + i + "\n");
        }
        repository.create();
        unpack();
        Path missing = object("HEAD:file1.properties");
        Path damaged = object("HEAD:file2.properties");
        Path swapped = object("HEAD:file3.properties");
        writable(missing);
        Files.delete(missing);
        writable(damaged);
        Files.writeString(damaged, "junk");
        writable(swapped);
        Files.write(swapped, Files.readAllBytes(object("HEAD:file4.properties")));

        Investigation investigation = investigate();

        assertEquals(3, investigation.gaps().get(HistoryGap.MISSING_FILE));
        assertTrue(find(investigation, SECRET + "0").inHistory());
        assertFalse(find(investigation, SECRET + "3").inHistory(), "the contents were swapped");
        assertTrue(find(investigation, SECRET + "5").inHistory(), "reading continued");
    }

    @Test
    void explainsDamagedCommitsAndLostBranches() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.commit("main", "readme.txt", "two\n");
        List<String> hashes = repository.create();
        unpack();
        Files.writeString(project.resolve(".git/refs/heads/lost"), "a".repeat(40) + "\n");
        assertEquals(1, investigate().gaps().get(HistoryGap.MISSING_COMMIT));

        Path commit = project.resolve(".git/objects/" + hashes.get(1).substring(0, 2) + "/"
                + hashes.get(1).substring(2));
        writable(commit);
        Files.writeString(commit, "junk");
        GitHistoryException error = assertThrows(GitHistoryException.class, this::investigate);
        assertTrue(error.getMessage().contains("damaged"));
    }

    @Test
    void readsRepositoriesWithLongHashesAndWithoutCommits() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.create("--object-format=sha256");
        ExposureTimeline timeline = only(investigate());
        assertEquals(64, timeline.events().getFirst().commit().hash().length());
        verifyEvidence(timeline, SECRET);

        project = Files.createDirectory(folder.resolve("empty"));
        git(project, "init", "-q");
        assertEquals(0, investigate().commits());
    }

    @Test
    void appliesTheScanOptionsToHistory() throws Exception {
        repository.commit("main", "node_modules/a.properties", CONFIG, "photo.png", CONFIG,
                "binary.txt", "\0" + CONFIG);
        repository.create();

        Investigation investigation = investigate();

        assertTrue(investigation.timelines().isEmpty());
        assertEquals(1, investigation.versions());
        assertTrue(investigation.complete());
    }

    @Test
    void makesNamesFromTheRepositorySafe() throws Exception {
        repository.commit("main", "app.properties", CONFIG, "\"b\\342\\200\\256fdp.txt\"", CONFIG);
        repository.create();
        git(project, "branch", "key-" + SyntheticSecrets.GITHUB_TOKEN);

        ExposureTimeline timeline = only(investigate());

        String all = timeline.toString();
        assertFalse(all.contains(SyntheticSecrets.GITHUB_TOKEN));
        assertFalse(all.contains("\u202E"), "reverses the reading direction");
        assertTrue(all.contains("b\uFFFDfdp.txt"));
        assertTrue(refs(timeline).getFirst().startsWith("key-"));
        assertFalse(all.contains(SECRET));
    }

    @Test
    void canBeCancelled() throws Exception {
        repository.commit("main", "app.properties", CONFIG);
        repository.create();
        ScanResult scan = scan(ScanOptions.defaults());
        try {
            Thread.currentThread().interrupt();
            assertThrows(ScanCancelledException.class, () -> investigator(ScanOptions.defaults(),
                    HistoryLimits.defaults()).investigate(scan, Map.of(), (finished, total) -> { }));
        } finally {
            Thread.interrupted();
        }
    }

    /**
     * Compares the timeline with what Git itself finds when it searches every commit for the
     * secret. This uses no code of LEAKLENS.
     */
    private void verifyEvidence(ExposureTimeline timeline, String secret) throws Exception {
        List<String> all = git(project, "rev-list", "--all").lines().toList();
        List<String> search = new ArrayList<>(List.of("grep", "-n", "-F", "-e", secret));
        search.addAll(all);
        // Each line starts with "commit:path:line:".
        List<String[]> matches = git(project, search.toArray(String[]::new)).lines()
                .map(line -> line.split(":", 4)).toList();
        Set<String> commits = matches.stream().map(match -> match[0]).collect(Collectors.toSet());
        assertEquals(commits.size(), timeline.commits());
        assertTrue(commits.contains(timeline.lastSeenIn().orElseThrow().hash()));

        assertFalse(timeline.events().isEmpty());
        for (ExposureEvent event : timeline.events()) {
            String hash = event.commit().hash();
            List<String> lines = matches.stream().filter(match -> match[0].equals(hash)
                    && match[1].equals(event.relativePath())).map(match -> match[2]).toList();
            assertEquals(event.occurrences(), lines.size(), event.toString());
            String place = hash + ":" + event.relativePath();
            if (event.lineNumber() > 0) {
                assertEquals(String.valueOf(event.lineNumber()), lines.getFirst());
            }
            if (!event.blob().isEmpty()) {
                assertEquals(event.blob(), git(project, "rev-parse", place));
            }
            String parents = git(project, "rev-list", "--no-walk", "--format=%P",
                    "--no-commit-header", hash);
            assertEquals(parents, String.join(" ", event.commit().parents()));
        }
        for (RefExposure ref : timeline.refs()) {
            assertEquals(ref.ref().commit(),
                    git(project, "rev-parse", ref.ref().name() + "^{commit}"));
            assertEquals(ref.atTip(), commits.contains(ref.ref().commit()));
        }
    }

    private void unpack() throws Exception {
        try (var packs = Files.list(project.resolve(".git/objects/pack"))) {
            for (Path pack : packs.toList()) {
                Path moved = folder.resolve(pack.getFileName());
                Files.move(pack, moved);
                if (moved.toString().endsWith(".pack")) {
                    git(project, Files.readAllBytes(moved), "unpack-objects", "-q");
                }
            }
        }
    }

    private Path object(String name) throws Exception {
        String hash = git(project, "rev-parse", name);
        return project.resolve(".git/objects/" + hash.substring(0, 2) + "/" + hash.substring(2));
    }

    private static void writable(Path file) {
        assertTrue(file.toFile().setWritable(true));
    }

    private Investigation investigate() throws LeakLensException {
        return investigate(ScanOptions.defaults(), HistoryLimits.defaults());
    }

    private Investigation investigate(ScanOptions options, HistoryLimits limits)
            throws LeakLensException {
        return investigator(options, limits).investigate(scan(options), known, (finished, total) -> { });
    }

    private HistoryInvestigator investigator(ScanOptions options, HistoryLimits limits) {
        return new HistoryInvestigator(analyzer, options, limits);
    }

    private ScanResult scan(ScanOptions options) throws LeakLensException {
        return new ScanService(options, analyzer).scan(project, new ScanListener() {
            @Override
            public void onDiscovery(int filesExamined) {
                // Progress is not needed here.
            }

            @Override
            public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                // Progress is not needed here.
            }
        });
    }

    private static ExposureTimeline only(Investigation investigation) {
        assertEquals(1, investigation.timelines().size());
        return investigation.timelines().getFirst();
    }

    private ExposureTimeline find(Investigation investigation, String secret) {
        Map<String, ExposureTimeline> timelines = investigation.timelines().stream()
                .collect(Collectors.toMap(ExposureTimeline::fingerprint, timeline -> timeline));
        ExposureTimeline timeline = timelines.get(fingerprinter.fingerprint(secret));
        assertTrue(timeline != null, "not found");
        return timeline;
    }

    private static List<String> describe(ExposureTimeline timeline) {
        return timeline.events().stream().map(event -> event.kind() + " " + event.relativePath()
                + ":" + event.lineNumber()).toList();
    }

    private static List<String> refs(ExposureTimeline timeline) {
        return timeline.refs().stream().map(ref -> ref.ref().name() + " " + ref.atTip()).toList();
    }
}
