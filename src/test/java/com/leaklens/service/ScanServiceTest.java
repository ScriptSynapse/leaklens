package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticSecrets;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.detection.Candidate;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.detection.DetectionRule;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.ScanResult;
import com.leaklens.model.Severity;
import com.leaklens.model.SkipReason;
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
            public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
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

    /** Another program can delete files after they were listed. The scan must still finish. */
    @Test
    void skipsFilesThatDisappearDuringTheScan() throws Exception {
        write("a.yml", "password: sunflower");
        write("b.yml", "password: marigold");
        RecordingListener deletesOneFile = new RecordingListener() {
            @Override
            public void onDiscovery(int filesExamined) {
                if (filesExamined == 2) {
                    assertTrue(project.resolve("a.yml").toFile().delete());
                }
            }
        };

        ScanResult result = service(DetectionEngine.createDefault()).scan(project, deletesOneFile);

        assertEquals(1, result.findings().size());
        assertEquals(1, result.discovery().files().size());
        assertEquals(1, result.discovery().countBySkipReason().get(SkipReason.UNREADABLE));
    }

    /** Windows lets a program lock a file, and other programs then cannot read it. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void skipsFilesThatAnotherProgramHasLocked() throws Exception {
        write("a.yml", "password: sunflower");
        write("b.yml", "password: marigold");
        try (FileChannel locked = FileChannel.open(project.resolve("a.yml"), StandardOpenOption.WRITE)) {
            locked.lock();

            ScanResult result = scan();

            assertEquals(1, result.findings().size());
            assertEquals(1, result.discovery().countBySkipReason().get(SkipReason.UNREADABLE));
        }
    }

    @Test
    void handlesAnEmptyFolderAndEmptyFiles() throws Exception {
        assertEquals(0, scan().discovery().files().size());

        write("empty.yml", "");
        write("blank.env", "\n\n\n");

        assertEquals(2, scan().discovery().files().size());
        assertTrue(scan().findings().isEmpty());
    }

    @Test
    void readsTheEncodingsWindowsProgramsWrite() throws Exception {
        String line = "password: sunflower";
        Files.write(project.resolve("notepad.yml"), ("\uFEFF" + line).getBytes(StandardCharsets.UTF_16LE));
        Files.write(project.resolve("bom.yml"), ("\uFEFF" + line).getBytes(StandardCharsets.UTF_8));

        assertEquals(2, scan().findings().size());
    }

    @Test
    void turnsAnUnexpectedErrorIntoAScanFailure() throws Exception {
        write("a.yml", "a: b");
        DetectionRule brokenRule = new DetectionRule("broken", 50) {
            @Override
            public String description() {
                return "Always fails";
            }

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
        return new ScanService(ScanOptions.defaults(),
                new SourceAnalyzer(engine, new Fingerprinter(new byte[] {1, 2, 3})));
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

    private static class RecordingListener implements ScanListener {

        private final List<String> events = new ArrayList<>();

        @Override
        public void onDiscovery(int filesExamined) {
            events.add("found " + filesExamined);
        }

        @Override
        public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
            events.add("analysed " + filesAnalysed + "/" + totalFiles);
        }
    }
}
