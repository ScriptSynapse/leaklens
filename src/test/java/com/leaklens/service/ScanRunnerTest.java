package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticProjects;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.detection.Candidate;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.detection.DetectionRule;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.AuditAction;
import com.leaklens.model.Finding;
import com.leaklens.model.ScanStatus;
import com.leaklens.model.ScanSummary;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.scanner.SourceText;

class ScanRunnerTest {

    @TempDir
    private Path folder;
    private Path project;
    private ApplicationServices services;

    @BeforeEach
    void open() throws Exception {
        project = SyntheticProjects.copy("online-shop", folder);
        services = ApplicationServices.open(folder.resolve("data"));
    }

    @Test
    void savesConfidenceAndAMaskedPreview() throws Exception {
        ScanSummary scan = run(new SilentListener()).saved();

        assertEquals(ScanStatus.COMPLETED, scan.status());
        List<Finding> findings = services.history().findFindings(scan.id());
        assertFalse(findings.isEmpty());
        for (Finding finding : findings) {
            assertTrue(finding.getConfidence() > 0);
            assertTrue(finding.getMaskedPreview().endsWith(Finding.MASK));
            // The number must agree with the text that explains the score.
            assertTrue(finding.getRisk().factors().get(1).explanation()
                    .startsWith(finding.getConfidence() + "% confident"));
        }
    }

    @Test
    void countsFindingsDuringTheScan() throws Exception {
        List<Integer> counts = new ArrayList<>();

        ScanSummary scan = run(new SilentListener() {
            @Override
            public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                counts.add(findings);
            }
        }).saved();

        assertEquals(scan.filesScanned(), counts.size());
        assertEquals(counts.stream().sorted().toList(), counts, "the count never goes down");
        assertEquals(scan.totalFindings(), counts.getLast());
    }

    @Test
    void recordsACancelledScanWithoutMixingItWithCompletedOnes() throws Exception {
        ScanSummary completed = run(new SilentListener()).saved();
        try {
            assertThrows(ScanCancelledException.class, () -> run(new SilentListener() {
                @Override
                public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                    Thread.currentThread().interrupt();
                }
            }));
        } finally {
            assertTrue(Thread.interrupted(), "the caller can still see the interruption");
        }

        HistoryService history = services.history();
        ScanSummary cancelled = history.findScanLog(10).getFirst();
        assertEquals(ScanStatus.CANCELLED, cancelled.status());
        assertEquals(1, cancelled.filesScanned());
        assertEquals(completed.projectId(), cancelled.projectId());
        assertEquals(2, history.findScanLog(10).size());
        // An unfinished scan has no findings. Everywhere else, that would look like a clean project.
        assertEquals(List.of(completed), history.findRecentScans(10));
        assertEquals(List.of(completed), history.findLatestScans());
        assertEquals(List.of(completed), history.findScans(completed.projectId()));
        assertTrue(history.findTrackedFindings().stream().allMatch(item -> item.stillDetected()));
        assertEquals(completed.id(), history.findPreviousScan(
                run(new SilentListener()).saved()).orElseThrow().id());
        assertTrue(history.findAuditLog(10).stream()
                .anyMatch(entry -> entry.action() == AuditAction.SCAN_STOPPED));
    }

    @Test
    void recordsAFailedScan() throws Exception {
        DetectionEngine broken = new DetectionEngine(List.of(new DetectionRule("broken", 50) {
            @Override
            public String description() {
                return "Always fails";
            }

            @Override
            public List<Candidate> detect(SourceText source) {
                throw new IllegalStateException("a defect in a rule");
            }
        }));
        ScanRunner runner = new ScanRunner(new ScanService(ScanOptions.defaults(),
                new SourceAnalyzer(broken, new Fingerprinter(new byte[] {1, 2, 3}))), services.history());

        assertThrows(ScanFailedException.class,
                () -> runner.run(project.toString(), new SilentListener(), () -> { }));

        assertEquals(ScanStatus.FAILED, scanLog().getFirst().status());
    }

    @Test
    void doesNotRecordAFolderThatCannotBeScanned() throws Exception {
        Path file = Files.writeString(folder.resolve("file.txt"), "not a folder");

        assertThrows(InvalidDirectoryException.class,
                () -> services.scanRunner(ScanOptions.defaults())
                .run(file.toString(), new SilentListener(), () -> { }));

        assertTrue(scanLog().isEmpty());
    }

    private List<ScanSummary> scanLog() throws Exception {
        return services.history().findScanLog(10);
    }

    private ScanRunner.Outcome run(ScanListener listener) throws Exception {
        return services.scanRunner(ScanOptions.defaults())
                .run(project.toString(), listener, () -> { });
    }
}
