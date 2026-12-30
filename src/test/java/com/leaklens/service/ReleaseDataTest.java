package com.leaklens.service;

import static com.leaklens.SyntheticRepository.git;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.leaklens.SyntheticProjects;
import com.leaklens.model.CaseFile;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.SavedInvestigation;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanSummary;
import com.leaklens.scanner.ScanOptions;

/**
 * Upgrades what the released programs really wrote. Versions 1.0.0 and 2.0.0 scanned the invented
 * online shop three times, and two of its findings got a decision. The files in
 * {@code src/test/resources/releases} are their databases as text, so changes stay visible.
 */
class ReleaseDataTest {

    private static final Path RELEASES = Path.of("src", "test", "resources", "releases");
    private static final String KEY = "-- Fingerprint key: ";

    @TempDir
    private Path folder;

    @ParameterizedTest
    @CsvSource({"1.0.0, 1", "2.0.0, 2"})
    void keepsTheDataOfAReleasedVersion(String version, int databaseVersion) throws Exception {
        Path project = SyntheticProjects.copy("online-shop", folder.toRealPath());
        DataFolder old = new DataFolder(folder.resolve("old"));
        restore(version, old, project);
        byte[] original = Files.readAllBytes(old.database());
        // Version 2 already uses today's folder. The data of version 1 is copied from its own.
        DataFolder current = databaseVersion == 1 ? new DataFolder(folder.resolve("new")) : old;

        ApplicationServices services = ApplicationServices.open(current, old);

        if (databaseVersion == 1) {
            assertArrayEquals(original, Files.readAllBytes(old.database()));
        }
        assertTrue(Files.exists(current.path().resolve(
                "leaklens-backup-v" + databaseVersion + ".db")));
        HistoryService history = services.history();
        List<ScanSummary> scans = history.findRecentScans(10);
        assertEquals(List.of(11, 12, 11),
                scans.stream().map(scan -> findings(history, scan)).toList());
        assertEquals(List.of("Only an example", "Replaced in the vault"),
                history.findFindings(scans.getFirst().id()).stream()
                        .map(Finding::getRemediationNote)
                        .filter(note -> !note.isEmpty()).sorted().toList());

        // The same key gives the same fingerprints, so nothing looks new.
        ScanComparison changes = services.scanRunner(ScanOptions.defaults())
                .run(project.toString(), new SilentListener(), () -> { }).changes().orElseThrow();
        assertEquals(11, changes.count(ScanChange.UNCHANGED));
        assertEquals(0, changes.count(ScanChange.NEW));
        assertEquals(1, history.findTrackedFindings().stream()
                .filter(tracked -> tracked.finding().getStatus() == FindingStatus.RESOLVED)
                .count());

        // An old project can be investigated, and its older data is still there afterwards.
        git(project, "init", "-q");
        git(project, "add", "-A", "-f");
        git(project, "commit", "-q", "-m", "x");
        SavedInvestigation saved = services.timelines(ScanOptions.defaults())
                .investigate(project.toString(), new SilentListener(), (finished, total) -> { });
        assertFalse(saved.investigation().timelines().isEmpty());
        long projectId = history.findProjects().getFirst().id();
        assertEquals(1, history.findProjects().size(), "it belongs to the project from before");
        CaseFile first = services.cases().findCase(
                services.cases().findCases(projectId).getFirst().id()).orElseThrow();
        assertTrue(first.latest().isPresent());
        assertEquals(4, history.findRecentScans(10).size());

        // Starting again must not upgrade or copy anything a second time.
        assertEquals(4,
                ApplicationServices.open(current, old).history().findRecentScans(10).size());
    }

    private static int findings(HistoryService history, ScanSummary scan) {
        try {
            return history.findFindings(scan.id()).size();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static void restore(String version, DataFolder target, Path project) throws Exception {
        Files.createDirectories(target.path());
        String text = Files.readString(RELEASES.resolve(version + ".sql")).replace("\r\n", "\n");
        Files.write(target.fingerprintKey(), HexFormat.of().parseHex(
                text.substring(KEY.length(), text.indexOf('\n'))));
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + target.database());
             Statement statement = connection.createStatement()) {
            for (String command : text.split(";\n")) {
                statement.execute(command);
            }
            try (PreparedStatement update = connection.prepareStatement(
                    "UPDATE projects SET root_directory = ?")) {
                update.setString(1, project.toString());
                update.executeUpdate();
            }
        }
    }
}
