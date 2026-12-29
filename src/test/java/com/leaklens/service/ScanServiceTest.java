package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticSecrets;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.detection.Candidate;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.detection.DetectionRule;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.ScanResult;
import com.leaklens.model.Severity;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.scanner.SourceText;

/** Runs complete scans on small projects created for each test. */
class ScanServiceTest {

    @TempDir
    private Path project;

    @Test
    void findsScoresAndSortsExposures() throws Exception {
        Files.createDirectory(project.resolve(".git"));
        write(".env.production", "DB_HOST=db1\nDB_PASSWORD=" + SyntheticSecrets.RANDOM_TEXT);
        write("src/App.java", "// first line\nString password = \"sunflower\";");
        write("config/app.yml", "password: ${DB_PASSWORD}");

        ScanResult result = scan();

        assertEquals(2, result.findings().size());
        Finding worst = result.findings().getFirst();
        assertEquals(CredentialType.DATABASE_PASSWORD, worst.getType());
        assertEquals(".env.production", worst.getRelativePath());
        assertEquals(2, worst.getLineNumber());
        assertEquals(Severity.CRITICAL, worst.getSeverity());
        assertEquals("src/App.java", result.findings().get(1).getRelativePath());
        assertEquals(1, result.ignoredCandidates());
        assertEquals(3, result.discovery().files().size());
        assertEquals(1, result.countBySeverity().get(Severity.CRITICAL));
        assertEquals(0, result.countBySeverity().get(Severity.LOW));
    }

    @Test
    void recognisesTheSameSecretInSeveralFiles() throws Exception {
        write("a.yml", "password: sunflower");
        write("b.properties", "admin.password=sunflower");
        write("c.yml", "password: marigold");

        List<Finding> findings = scan().findings();

        assertEquals(findings.get(0).getFingerprint(), findings.get(1).getFingerprint());
        assertEquals(findings.get(2).getRiskScore() + 5, findings.get(0).getRiskScore());
        assertEquals("c.yml", findings.get(2).getRelativePath());
    }

    @Test
    void neverIncludesASecretInItsResults() throws Exception {
        write("App.java", "String password = \"" + SyntheticSecrets.PASSWORD + "\";");

        Finding finding = scan().findings().getFirst();

        String everything = finding.getRisk() + finding.getFingerprint() + finding.getRelativePath()
                + finding;
        assertFalse(everything.contains(SyntheticSecrets.PASSWORD));
    }

    @Test
    void givesTheSameResultEveryTime() throws Exception {
        for (int i = 0; i < 40; i++) {
            write("file" + i + ".yml", "password: sunflower" + i);
        }

        assertEquals(describe(scan()), describe(scan()));
    }

    @Test
    void reportsProgressUpToTheTotal() throws Exception {
        write("a.yml", "a: b");
        write("b.yml", "a: b");
        RecordingListener listener = new RecordingListener();

        service(DetectionEngine.createDefault()).scan(project, listener);

        assertEquals(List.of("found 1", "found 2", "analysed 1/2", "analysed 2/2"), listener.events);
    }

    @Test
    void canBeCancelledDuringAnalysis() throws Exception {
        write("a.yml", "a: b");
        write("b.yml", "a: b");
        ScanListener cancelsAfterFirstFile = new ScanListener() {
            @Override
            public void onDiscovery(int filesExamined) {
                // Discovery is allowed to finish.
            }

            @Override
            public void onAnalysis(int filesAnalysed, int totalFiles) {
                Thread.currentThread().interrupt();
            }
        };
        try {
            assertThrows(ScanCancelledException.class,
                    () -> service(DetectionEngine.createDefault()).scan(project, cancelsAfterFirstFile));
        } finally {
            assertTrue(Thread.interrupted());
        }
    }

    @Test
    void turnsAnUnexpectedErrorIntoAScanFailure() throws Exception {
        write("a.yml", "a: b");
        DetectionRule brokenRule = new DetectionRule("broken", 50) {
            @Override
            public List<Candidate> detect(SourceText source) {
                throw new IllegalStateException("rule failed");
            }
        };

        assertThrows(ScanFailedException.class, () -> service(new DetectionEngine(List.of(brokenRule)))
                .scan(project, new RecordingListener()));
    }

    private ScanResult scan() throws Exception {
        return service(DetectionEngine.createDefault()).scan(project, new RecordingListener());
    }

    private static ScanService service(DetectionEngine engine) {
        return new ScanService(ScanOptions.defaults(), engine, new Fingerprinter(new byte[] {1, 2, 3}));
    }

    private static List<String> describe(ScanResult result) {
        return result.findings().stream()
                .map(finding -> finding.getRelativePath() + finding.getRisk() + finding.getFingerprint())
                .toList();
    }

    private void write(String relativePath, String content) throws IOException {
        Path file = project.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private static final class RecordingListener implements ScanListener {

        private final List<String> events = new ArrayList<>();

        @Override
        public void onDiscovery(int filesExamined) {
            events.add("found " + filesExamined);
        }

        @Override
        public void onAnalysis(int filesAnalysed, int totalFiles) {
            events.add("analysed " + filesAnalysed + "/" + totalFiles);
        }
    }
}
