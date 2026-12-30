package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticSecrets;
import com.leaklens.exception.ReportException;
import com.leaklens.model.AuditAction;
import com.leaklens.model.CredentialType;
import com.leaklens.model.DiscoveryResult;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.Project;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.RiskFactor;
import com.leaklens.model.ScanResult;
import com.leaklens.model.ScanSummary;
import com.leaklens.reports.ReportFormat;

class ReportServiceTest {

    @TempDir
    private Path folder;
    private ApplicationServices services;

    @BeforeEach
    void openServices() throws Exception {
        services = ApplicationServices.open(folder.resolve("data"));
    }

    @Test
    void containsEverythingAReportNeeds() throws Exception {
        save(finding("old.yml", 40));
        ScanSummary scan = save(finding("config/app.yml", 85), finding("test.yml", 25));
        Finding first = services.history().findFindings(scan.id()).getFirst();
        services.history().updateFinding(scan.projectId(), first, FindingStatus.RESOLVED, "my note");

        for (ReportFormat format : ReportFormat.values()) {
            String report = export(scan, format, false);

            for (String expected : List.of("shop", "Scan date", "Files scanned", "Total findings",
                    "Critical", "config/app.yml", "85", "Revoke this key with its provider",
                    "Confidence", Finding.MASK, FindingKey.of(first).reference(),
                    "Resolved", "50%", "No longer detected", "why it matters")) {
                assertTrue(report.contains(expected), format + " report without: " + expected);
            }
            assertFalse(report.contains("my note"));
            assertTrue(export(scan, format, true).contains("my note"));
        }
        assertEquals(AuditAction.REPORT_EXPORTED,
                services.history().findAuditLog(1).getFirst().action());
    }

    /** Runs a real scan and reads the finished files back, as someone receiving them could. */
    @Test
    void neverContainsADetectedSecret() throws Exception {
        List<String> secrets = List.of(SyntheticSecrets.PASSWORD, SyntheticSecrets.AWS_ACCESS_KEY,
                SyntheticSecrets.GITHUB_TOKEN, SyntheticSecrets.STRIPE_KEY, SyntheticSecrets.jwt(),
                SyntheticSecrets.RANDOM_TEXT);
        Path project = Files.createDirectory(folder.resolve("project"));
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < secrets.size(); i++) {
            content.append("password").append(i).append(" = \"").append(secrets.get(i)).append("\"\n");
        }
        Files.writeString(project.resolve("leaky.py"), content);
        ScanSummary scan = services.history().save(services.scans().scan(project, new ScanListener() {
            @Override
            public void onDiscovery(int filesExamined) {
                // Progress is not needed here.
            }

            @Override
            public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                // Progress is not needed here.
            }
        }));
        assertEquals(secrets.size(), scan.totalFindings());

        for (ReportFormat format : ReportFormat.values()) {
            // Without line breaks, a secret that was split over two lines is found as well.
            String report = export(scan, format, true).replaceAll("\\s", "");

            assertTrue(report.contains("leaky.py"));
            for (String secret : secrets) {
                assertFalse(report.contains(secret), "A detected secret is in the report");
            }
        }
    }

    @Test
    void doesNotLetFileNamesBecomeFormulas() throws Exception {
        ScanSummary scan = save(finding("=cmd|' /C calc'!A0.yml", 50), finding("a\",\"b.yml", 40));

        String report = export(scan, ReportFormat.CSV, false);

        assertTrue(report.contains("\"'=cmd|' /C calc'!A0.yml\""));
        assertTrue(report.contains("\"a\"\",\"\"b.yml\""));
    }

    @Test
    void createsAPdfWithUnusualNamesAndManyPages() throws Exception {
        List<Finding> findings = new ArrayList<>();
        findings.add(finding("名字/ключ/clé\u202Egpj.yml", 90));
        findings.add(finding("x".repeat(2000) + "/end.yml", 80));
        for (int i = 0; i < 300; i++) {
            findings.add(finding("src/file" + i + ".yml", 50));
        }
        ScanSummary scan = save(findings.toArray(Finding[]::new));

        String report = export(scan, ReportFormat.PDF, false);

        assertTrue(report.contains("ключ/clé?gpj.yml"));
        assertTrue(report.contains("src/file299.yml"));
        assertTrue(report.contains("Page 2 of "));
    }

    @Test
    void createsAReportOfACleanProject() throws Exception {
        ScanSummary scan = save();
        for (ReportFormat format : ReportFormat.values()) {
            assertTrue(export(scan, format, false).contains("Nothing to resolve"));
        }
    }

    @Test
    void leavesNothingBehindWhenSavingFails() throws Exception {
        ScanSummary scan = save();
        Path target = Files.createDirectories(folder.resolve("out/report.pdf"));
        Files.writeString(target.resolve("keep.txt"), "a folder with this name is in the way");

        assertThrows(ReportException.class,
                () -> services.reports().export(scan, ReportFormat.PDF, false, target));

        try (Stream<Path> files = Files.list(target.getParent())) {
            assertArrayEquals(new Path[] {target}, files.toArray());
        }
    }

    private String export(ScanSummary scan, ReportFormat format, boolean notes) throws Exception {
        Path file = folder.resolve("reports/report." + format.extension());
        services.reports().export(scan, format, notes, file);
        if (format == ReportFormat.CSV) {
            return Files.readString(file);
        }
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            return new PDFTextStripper().getText(document);
        }
    }

    private ScanSummary save(Finding... findings) throws Exception {
        Path root = Path.of("work", "shop").toAbsolutePath();
        return services.history().save(new ScanResult(Project.fromDirectory(root), Instant.now(),
                Instant.now(), new DiscoveryResult(root, List.of(), List.of()), List.of(findings), 0));
    }

    private static Finding finding(String path, int score) {
        return new Finding(CredentialType.API_KEY, path, 7, 80, Finding.MASK,
                new RiskAssessment(List.of(
                new RiskFactor("Factor", score, 100, "why it matters"))), "a".repeat(64));
    }
}
