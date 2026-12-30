package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticProjects;
import com.leaklens.config.Settings;
import com.leaklens.config.Theme;
import com.leaklens.model.CredentialType;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.TrackedFinding;
import com.leaklens.reports.ReportFormat;

/** Follows one project from the first scan to the final report, using every part together. */
class WorkflowTest {

    @TempDir
    private Path folder;

    @Test
    void followsAnExposureFromDetectionToReport() throws Exception {
        Path project = SyntheticProjects.copy("online-shop", folder);
        ApplicationServices services = open();
        ScanSummary first = scan(services, project);

        // The user decides to deal with the JWT secret, but forgets to remove it from the file.
        ScannedFinding jwt = services.history().findFindings(List.of(first)).stream()
                .filter(item -> item.finding().getType() == CredentialType.JWT_SIGNING_SECRET)
                .findFirst().orElseThrow();
        services.history().updateFinding(first.projectId(), jwt.finding(), FindingStatus.RESOLVED,
                "Replaced in the vault");
        scan(services, project);
        assertTrue(track(services, CredentialType.JWT_SIGNING_SECRET).foundAfterResolving());

        // Then the file is really cleaned up. LEAKLENS is restarted before the next scan.
        Path yaml = project.resolve("src/main/resources/application.yml");
        Files.writeString(yaml, "# new first line\n" + Files.readString(yaml)
                .replace("velvet-Harbor-31", "${JWT_SECRET}"));
        services = open();
        ScanSummary last = scan(services, project);

        ScanComparison changes = services.history()
                .compare(services.history().findPreviousScan(last).orElseThrow(), last);
        assertEquals(1, changes.count(ScanChange.NOT_DETECTED));
        assertEquals(10, changes.count(ScanChange.UNCHANGED), "Moved lines are not new findings");
        TrackedFinding fixed = track(services, CredentialType.JWT_SIGNING_SECRET);
        assertFalse(fixed.stillDetected());
        assertFalse(fixed.foundAfterResolving());
        assertEquals("Replaced in the vault", fixed.finding().getRemediationNote());

        for (ReportFormat format : ReportFormat.values()) {
            services.reports().export(last, format, true,
                    folder.resolve("data/report." + format.extension()));
        }
        assertNoSecretWasWritten();
    }

    @Test
    void appliesSavedSettingsToTheNextScan() throws Exception {
        Path project = SyntheticProjects.copy("online-shop", folder);
        ApplicationServices services = open();
        services.settings().save(Settings.parse("yml js", "", "1", folder.toString(), Theme.DARK));

        ScanSummary scan = scan(open(), project);

        // Without skipped folders, the dependency in node_modules is scanned as well.
        assertEquals(3, scan.filesScanned());
        assertEquals(5, scan.totalFindings());
    }

    private ApplicationServices open() throws Exception {
        return ApplicationServices.open(folder.resolve("data"));
    }

    private static ScanSummary scan(ApplicationServices services, Path project) throws Exception {
        return services.history().save(services.scans().scan(project, new SilentListener()));
    }

    private static TrackedFinding track(ApplicationServices services, CredentialType type)
            throws Exception {
        return services.history().findTrackedFindings().stream()
                .filter(item -> item.finding().getType() == type)
                .findFirst().orElseThrow();
    }

    /** Searches every file LEAKLENS wrote: the database, key, settings and both reports. */
    private void assertNoSecretWasWritten() throws Exception {
        StringBuilder written = new StringBuilder();
        try (Stream<Path> files = Files.list(folder.resolve("data"))) {
            for (Path file : files.toList()) {
                written.append(Files.readString(file, StandardCharsets.ISO_8859_1));
            }
        }
        try (PDDocument pdf = Loader.loadPDF(folder.resolve("data/report.pdf").toFile())) {
            written.append(new PDFTextStripper().getText(pdf));
        }
        assertTrue(written.toString().contains("StorageClient.java"), "The search itself works");
        for (String secret : SyntheticProjects.onlineShopSecrets()) {
            assertFalse(written.toString().contains(secret), "A detected secret was written");
        }
    }
}
