package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticSecrets;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.database.Database;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.LeakLensException;
import com.leaklens.model.AuditAction;
import com.leaklens.model.AuditEntry;
import com.leaklens.model.CredentialType;
import com.leaklens.model.DiscoveryResult;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.Project;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.RiskFactor;
import com.leaklens.model.ScanResult;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.model.SkipReason;
import com.leaklens.model.SkippedPath;
import com.leaklens.model.SourceFile;
import com.leaklens.model.TrackedFinding;
import com.leaklens.scanner.ScanOptions;

class HistoryServiceTest {

    private static final Instant START = Instant.parse("2026-01-10T10:00:00Z");
    private static final String FINGERPRINT_A = "a".repeat(64);
    private static final String FINGERPRINT_B = "b".repeat(64);

    @TempDir
    private Path folder;
    private HistoryService history;

    @BeforeEach
    void openDatabase() throws Exception {
        history = reopen();
    }

    @Test
    void restoresASavedScanAfterARestart() throws Exception {
        Finding original = finding("src/App.java", 85, FINGERPRINT_A);
        history.save(scan("shop", START, finding("b.yml", 30, FINGERPRINT_B), original));

        HistoryService restarted = reopen();
        ScanSummary summary = restarted.findRecentScans(10).getFirst();
        List<Finding> findings = restarted.findFindings(summary.id());

        assertEquals("shop", summary.projectName());
        assertEquals(START, summary.startedAt());
        assertEquals(2, summary.duration().toSeconds());
        assertEquals(1, summary.filesScanned());
        assertEquals(1, summary.filesSkipped());
        assertEquals(120, summary.bytesScanned());
        assertEquals(3, summary.ignoredCandidates());
        assertEquals(2, summary.totalFindings());
        assertEquals(1, summary.findingsBySeverity().get(Severity.CRITICAL));
        assertEquals(0, summary.findingsBySeverity().get(Severity.HIGH));
        assertEquals(List.of(Severity.values()), List.copyOf(summary.findingsBySeverity().keySet()));

        Finding restored = findings.getFirst();
        assertEquals(original.getType(), restored.getType());
        assertEquals(original.getRelativePath(), restored.getRelativePath());
        assertEquals(original.getLineNumber(), restored.getLineNumber());
        assertEquals(original.getRisk(), restored.getRisk());
        assertEquals(original.getFingerprint(), restored.getFingerprint());
        assertEquals(FindingStatus.OPEN, restored.getStatus());
    }

    @Test
    void listsScansNewestFirstAndStoresEachProjectOnce() throws Exception {
        history.save(scan("shop", START));
        history.save(scan("shop", START.plusSeconds(60)));
        history.save(scan("blog", START.plusSeconds(30)));

        assertEquals(List.of("blog", "shop"),
                history.findProjects().stream().map(saved -> saved.project().name()).toList());
        assertEquals(List.of("shop", "blog", "shop"),
                history.findRecentScans(10).stream().map(ScanSummary::projectName).toList());
        assertEquals(1, history.findRecentScans(1).size());
        long shopId = history.findProjects().get(1).id();
        assertEquals(List.of(START.plusSeconds(60), START),
                history.findScans(shopId).stream().map(ScanSummary::startedAt).toList());
    }

    @Test
    void findsOnlyTheNewestScanOfEachProject() throws Exception {
        history.save(scan("shop", START.plusSeconds(60), finding("new.yml", 40, FINGERPRINT_A)));
        history.save(scan("shop", START, finding("old.yml", 90, FINGERPRINT_A)));
        history.save(scan("blog", START, finding("blog.yml", 70, FINGERPRINT_B)));

        List<ScanSummary> latest = history.findLatestScans();

        assertEquals(List.of("blog.yml", "new.yml"), history.findFindings(latest).stream()
                .map(item -> item.finding().getRelativePath()).toList());
    }

    @Test
    void comparesTwoScansOfAProject() throws Exception {
        ScanSummary first = history.save(scan("shop", START, finding("back.yml", 90, FINGERPRINT_A)));
        ScanSummary second = history.save(scan("shop", START.plusSeconds(60),
                finding("same.yml", 50, FINGERPRINT_A), finding("gone.yml", 50, FINGERPRINT_B)));
        ScanSummary third = history.save(scan("shop", START.plusSeconds(120),
                finding("same.yml", 50, FINGERPRINT_A), finding("back.yml", 90, FINGERPRINT_A),
                finding("new.yml", 40, FINGERPRINT_B)));
        history.save(scan("blog", START.plusSeconds(90), finding("new.yml", 40, FINGERPRINT_B)));

        assertEquals(second, history.findPreviousScan(third).orElseThrow());
        assertTrue(history.findPreviousScan(first).isEmpty());
        assertEquals(List.of("NEW new.yml", "RECURRING back.yml", "UNCHANGED same.yml",
                "NOT_DETECTED gone.yml"), history.compare(second, third).findings().stream()
                .map(row -> row.change() + " " + row.item().finding().getRelativePath()).toList());
    }

    @Test
    void followsEachExposureThroughAllScans() throws Exception {
        ScanSummary first = history.save(scan("shop", START, finding("a.yml", 50, FINGERPRINT_A),
                finding("a.yml", 50, FINGERPRINT_A), finding("gone.yml", 70, FINGERPRINT_B)));
        Finding decided = history.findFindings(first.id()).get(1);
        history.updateFinding(first.projectId(), decided, FindingStatus.RESOLVED, "");
        Instant later = Instant.now().plusSeconds(60);
        history.save(scan("shop", later, finding("a.yml", 55, FINGERPRINT_A)));

        List<TrackedFinding> tracked = history.findTrackedFindings();

        assertEquals(2, tracked.size());
        TrackedFinding gone = tracked.getFirst();
        assertEquals("gone.yml", gone.finding().getRelativePath());
        assertEquals(1, gone.sightings().scans());
        assertFalse(gone.stillDetected());
        assertTrue(gone.goneButOpen());
        TrackedFinding again = tracked.getLast();
        assertEquals(55, again.finding().getRiskScore(), "Shows the newest scan");
        assertEquals(2, again.sightings().scans());
        assertEquals(START.plusSeconds(2), again.sightings().firstSeen());
        assertTrue(again.foundAfterResolving());
    }

    @Test
    void doesNotReportAFreshDecisionAsFoundAgain() throws Exception {
        ScanSummary scan = history.save(scan("shop", START, finding("a.yml", 50, FINGERPRINT_A)));
        history.updateFinding(scan.projectId(), history.findFindings(scan.id()).getFirst(),
                FindingStatus.RESOLVED, "");

        assertFalse(history.findTrackedFindings().getFirst().foundAfterResolving());
    }

    @Test
    void savesNothingIfOneFindingIsInvalid() throws Exception {
        ScanResult result = scan("shop", START, finding("a.yml", 50, FINGERPRINT_A),
                finding("b.yml", 50, "not a fingerprint"));

        assertThrows(DatabaseException.class, () -> history.save(result));

        assertTrue(history.findProjects().isEmpty());
        assertTrue(history.findRecentScans(10).isEmpty());
        assertTrue(history.findAuditLog(10).isEmpty());
    }

    @Test
    void remembersADecisionInLaterScansOfTheSameProject() throws Exception {
        ScanSummary first = history.save(scan("shop", START, finding("a.yml", 50, FINGERPRINT_A)));
        Finding finding = history.findFindings(first.id()).getFirst();
        history.updateFinding(first.projectId(), finding, FindingStatus.UNDER_REVIEW, "checking");
        history.updateFinding(first.projectId(), finding, FindingStatus.FALSE_POSITIVE, "  demo value ");

        ScanSummary second = history.save(scan("shop", START.plusSeconds(60),
                finding("a.yml", 50, FINGERPRINT_A), finding("copy.yml", 40, FINGERPRINT_A)));
        ScanSummary other = history.save(scan("blog", START, finding("a.yml", 50, FINGERPRINT_A)));
        List<Finding> later = history.findFindings(second.id());

        assertEquals(FindingStatus.FALSE_POSITIVE, finding.getStatus());
        assertEquals(FindingStatus.FALSE_POSITIVE, later.get(0).getStatus());
        assertEquals("demo value", later.get(0).getRemediationNote());
        assertEquals(FindingStatus.OPEN, later.get(1).getStatus(), "Different file");
        assertEquals(FindingStatus.OPEN, history.findFindings(other.id()).getFirst().getStatus(),
                "Different project");
    }

    @Test
    void leavesTheFindingUnchangedIfItsDecisionCannotBeSaved() {
        Finding finding = finding("a.yml", 50, FINGERPRINT_A);

        assertThrows(DatabaseException.class,
                () -> history.updateFinding(999, finding, FindingStatus.RESOLVED, "done"));

        assertEquals(FindingStatus.OPEN, finding.getStatus());
    }

    @Test
    void deletesAScanButKeepsTheOthers() throws Exception {
        ScanSummary first = history.save(scan("shop", START, finding("a.yml", 50, FINGERPRINT_A)));
        ScanSummary second = history.save(scan("shop", START, finding("a.yml", 50, FINGERPRINT_A)));

        assertTrue(history.deleteScan(first.id()));
        assertFalse(history.deleteScan(first.id()));

        assertTrue(history.findFindings(first.id()).isEmpty());
        assertEquals(1, history.findFindings(second.id()).size());
    }

    @Test
    void deletesAProjectWithItsHistoryButKeepsTheAuditLog() throws Exception {
        ScanSummary scan = history.save(scan("shop", START, finding("a.yml", 50, FINGERPRINT_A)));
        history.updateFinding(scan.projectId(), finding("a.yml", 50, FINGERPRINT_A),
                FindingStatus.RESOLVED, "a private note");

        assertTrue(history.deleteProject(scan.projectId()));
        assertFalse(history.deleteProject(scan.projectId()));

        assertTrue(history.findRecentScans(10).isEmpty());
        assertTrue(history.findFindings(scan.id()).isEmpty());
        List<AuditEntry> log = history.findAuditLog(10);
        assertEquals(List.of(AuditAction.PROJECT_DELETED, AuditAction.FINDING_UPDATED,
                AuditAction.SCAN_SAVED), log.stream().map(AuditEntry::action).toList());
        assertEquals("API key in a.yml set to Resolved", log.get(1).detail());
        assertEquals(List.of(log.get(1)), history.findDecisions(10));
        assertEquals("", log.get(1).project(), "the project no longer exists");
    }

    @Test
    void treatsSqlInAFileNameAsOrdinaryText() throws Exception {
        String name = "x'); DROP TABLE findings; --.yml";

        ScanSummary scan = history.save(scan("shop", START, finding(name, 50, FINGERPRINT_A)));

        assertEquals(name, history.findFindings(scan.id()).getFirst().getRelativePath());
    }

    @Test
    void acceptsSeveralSavesAtTheSameTime() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            List<Future<ScanSummary>> saves = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                saves.add(executor.submit(
                        () -> history.save(scan("shop", START, finding("a.yml", 50, FINGERPRINT_A)))));
            }
            for (Future<ScanSummary> save : saves) {
                save.get();
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(1, history.findProjects().size());
        assertEquals(12, history.findRecentScans(100).size());
    }

    /** Runs a real scan, then searches every byte of the database files for the secrets. */
    @Test
    void neverWritesADetectedSecretToDisk() throws Exception {
        List<String> secrets = List.of(SyntheticSecrets.PASSWORD, SyntheticSecrets.AWS_ACCESS_KEY,
                SyntheticSecrets.GITHUB_TOKEN, SyntheticSecrets.STRIPE_KEY, SyntheticSecrets.jwt(),
                SyntheticSecrets.RANDOM_TEXT);
        Path project = Files.createDirectory(folder.resolve("project"));
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < secrets.size(); i++) {
            content.append("password").append(i).append(" = \"").append(secrets.get(i)).append("\"\n");
        }
        Files.writeString(project.resolve("leaky.py"), content);
        ScanResult result = new ScanService(ScanOptions.defaults(),
                new SourceAnalyzer(DetectionEngine.createDefault(),
                        new Fingerprinter(new byte[] {1, 2, 3}))).scan(project, new ScanListener() {
                    @Override
                    public void onDiscovery(int filesExamined) {
                        // Progress is not needed here.
                    }

                    @Override
                    public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                        // Progress is not needed here.
                    }
                });

        ScanSummary saved = history.save(result);

        assertEquals(secrets.size(), saved.totalFindings());
        String stored = readDatabaseFiles();
        // Proves that the search works: text that should be stored can be found.
        assertTrue(stored.contains("leaky.py"));
        for (String secret : secrets) {
            assertFalse(stored.contains(secret), "A detected secret was written to disk");
        }
    }

    private HistoryService reopen() throws LeakLensException {
        return new HistoryService(Database.open(databaseFolder().resolve("leaklens.db")),
                new NoteGuard(DetectionEngine.createDefault(), new Fingerprinter(new byte[] {1, 2, 3})));
    }

    private Path databaseFolder() {
        return folder.resolve("data");
    }

    private String readDatabaseFiles() throws Exception {
        StringBuilder stored = new StringBuilder();
        try (Stream<Path> files = Files.list(databaseFolder())) {
            for (Path file : files.toList()) {
                // ISO-8859-1 turns every byte into one character, so nothing is lost.
                stored.append(Files.readString(file, StandardCharsets.ISO_8859_1));
            }
        }
        return stored.toString();
    }

    private static ScanResult scan(String projectName, Instant startedAt, Finding... findings) {
        Path root = Path.of("work", projectName).toAbsolutePath();
        DiscoveryResult discovery = new DiscoveryResult(root,
                List.of(new SourceFile(root.resolve("a.yml"), "a.yml", "yml", 120)),
                List.of(new SkippedPath("logo.png", SkipReason.UNSUPPORTED_TYPE)));
        return new ScanResult(Project.fromDirectory(root), startedAt, startedAt.plusSeconds(2),
                discovery, List.of(findings), 3);
    }

    private static Finding finding(String relativePath, int score, String fingerprint) {
        return new Finding(CredentialType.API_KEY, relativePath, 7, 80, Finding.MASK,
                new RiskAssessment(List.of(
                new RiskFactor("First factor", 20, 40, "first reason"),
                new RiskFactor("Second factor", score - 20, 80, "second reason"))), fingerprint);
    }
}
