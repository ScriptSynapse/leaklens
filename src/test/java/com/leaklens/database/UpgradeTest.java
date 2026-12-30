package com.leaklens.database;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.exception.DatabaseException;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.ScanStatus;
import com.leaklens.model.ScanSummary;

/** Opens databases from version 1 with the current version. */
class UpgradeTest {

    @TempDir
    private Path folder;
    private Path file;
    private Path backup;

    @BeforeEach
    void createVersion1() throws Exception {
        file = folder.resolve("leaklens.db");
        backup = folder.resolve("leaklens-backup-v1.db");
        try (Connection connection = connect(file)) {
            new SchemaManager().upgrade(connection, 1);
        }
        execute(file, "INSERT INTO projects VALUES (1, 'shop', '/work/shop', 1000)");
        execute(file, "INSERT INTO scans VALUES (1, 1, 1000, 3000, 5, 2, 900, 4)");
        String fingerprint = "a".repeat(64);
        execute(file, "INSERT INTO findings VALUES (1, 1, 'API_KEY', 'a.yml', 7, 60, '"
                + fingerprint + "'), (2, 1, 'PASSWORD', 'b.yml', 8, 20, '" + "b".repeat(64) + "')");
        execute(file, "INSERT INTO risk_factors VALUES "
                + "(1, 0, 'Detection confidence', 16, 25, '65% confident: known format'),"
                + "(1, 1, 'Other', 44, 75, '99 reasons'), (2, 0, 'Other', 20, 75, 'none')");
        execute(file, "INSERT INTO remediations VALUES (1, 1, '" + fingerprint
                + "', 'a.yml', 'RESOLVED', 'Replaced', 4000)");
    }

    @Test
    void keepsTheHistoryAndFillsInTheNewColumns() throws Exception {
        Database database = Database.open(file);

        ScanSummary scan = database.inTransaction(daos -> daos.scans().findRecent(10)).getFirst();
        var findings = database.inTransaction(daos -> daos.findings().findByScan(scan.id()));
        assertEquals(ScanStatus.COMPLETED, scan.status());
        assertEquals(5, scan.filesScanned());
        assertEquals(2, findings.size());
        Finding key = findings.getFirst();
        assertEquals(65, key.getConfidence());
        assertEquals("", key.getMaskedPreview());
        assertEquals(60, key.getRiskScore());
        assertEquals(FindingStatus.RESOLVED, key.getStatus());
        assertEquals("Replaced", key.getRemediationNote());
        assertEquals(0, findings.getLast().getConfidence(), "it was not recorded");
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4})
    void upgradesLaterVersionsWithoutChangingTheirData(int version) throws Exception {
        try (Connection connection = connect(file)) {
            new SchemaManager().upgrade(connection, version);
        }

        Database.open(file);

        assertEquals(version, number(
                folder.resolve("leaklens-backup-v" + version + ".db"), "PRAGMA user_version"));
        assertEquals(2, number(file, "SELECT COUNT(*) FROM findings"));
        assertEquals(1, number(file, "SELECT COUNT(*) FROM remediations"));
        assertEquals(0, number(file, "SELECT COUNT(*) FROM investigations"));
        assertEquals(0, number(file, "SELECT COUNT(*) FROM exposure_cases"));
    }

    @Test
    void backsUpTheOldDatabaseOnce() throws Exception {
        Database.open(file);

        assertEquals(1, number(backup, "PRAGMA user_version"));
        assertEquals(2, number(backup, "SELECT COUNT(*) FROM findings"));
        assertEquals("ok", text(backup, "PRAGMA integrity_check"));

        Files.delete(backup);
        Database.open(file);
        assertFalse(Files.exists(backup), "nothing is left to upgrade");
    }

    @Test
    void makesNoBackupOfANewDatabase() throws Exception {
        Path other = folder.resolve("new/leaklens.db");
        Database.open(other);

        try (var files = Files.list(other.getParent())) {
            assertEquals(1, files.count());
        }
        assertEquals(SchemaManager.CURRENT_VERSION, number(other, "PRAGMA user_version"));
    }

    @Test
    void undoesAnUpgradeThatFails() throws Exception {
        // The last step of the upgrade adds this column, so it fails after the others.
        execute(file, "ALTER TABLE findings ADD COLUMN masked_preview TEXT");

        assertThrows(DatabaseException.class, () -> Database.open(file));

        assertEquals(1, number(file, "PRAGMA user_version"));
        assertThrows(SQLException.class, () -> number(file, "SELECT COUNT(status) FROM scans"));
        assertEquals(2, number(file, "SELECT COUNT(*) FROM findings"));
    }

    @Test
    void doesNotUpgradeWithoutABackup() throws Exception {
        // A folder in place of the temporary copy cannot be replaced, because it is not empty.
        Files.createDirectories(folder.resolve("leaklens-backup-v1.db.tmp/in the way"));

        DatabaseException error = assertThrows(DatabaseException.class, () -> Database.open(file));

        assertTrue(error.getMessage().contains("could not be backed up"));
        assertEquals(1, number(file, "PRAGMA user_version"));
    }

    @Test
    void copiesADatabaseWithoutChangingIt() throws Exception {
        byte[] before = Files.readAllBytes(file);

        Database.copy(file, backup);

        assertArrayEquals(before, Files.readAllBytes(file));
        assertEquals(2, number(backup, "SELECT COUNT(*) FROM findings"));
    }

    private static Connection connect(Path database) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + database);
    }

    private static void execute(Path database, String sql) throws SQLException {
        try (Connection connection = connect(database);
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static int number(Path database, String sql) throws SQLException {
        return Integer.parseInt(text(database, sql));
    }

    private static String text(Path database, String sql) throws SQLException {
        try (Connection connection = connect(database);
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery(sql)) {
            return row.getString(1);
        }
    }
}
