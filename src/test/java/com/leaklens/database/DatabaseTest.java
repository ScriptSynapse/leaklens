package com.leaklens.database;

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
import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.HistoryUnusableException;
import com.leaklens.model.Project;

class DatabaseTest {

    @TempDir
    private Path folder;
    private Path file;

    @BeforeEach
    void chooseFile() {
        file = folder.resolve("data").resolve("leaklens.db");
    }

    @Test
    void createsEveryTableTheFirstTime() throws Exception {
        Database.open(file);

        assertEquals(Set.of("projects", "scans", "findings", "risk_factors", "remediations",
                "audit_logs", "investigations", "investigation_gaps", "git_commits", "exposures",
                "exposure_events", "exposure_refs", "exposure_locations",
                "key_check", "exposure_cases", "case_events"), tableNames());
    }

    @Test
    void keepsExistingDataWhenOpenedAgain() throws Exception {
        addProject(Database.open(file), "shop");

        assertEquals(1, Database.open(file).inTransaction(daos -> daos.projects().findAll()).size());
    }

    @Test
    void undoesEverythingWhenPartOfTheWorkFails() throws Exception {
        Database database = Database.open(file);

        assertThrows(DatabaseException.class, () -> database.inTransaction(daos -> {
            daos.projects().findOrCreate(project("shop"), Instant.now());
            throw new SQLException("failure after the first change");
        }));
        assertThrows(IllegalStateException.class, () -> database.inTransaction(daos -> {
            daos.projects().findOrCreate(project("shop"), Instant.now());
            throw new IllegalStateException("unexpected error");
        }));

        assertTrue(database.inTransaction(daos -> daos.projects().findAll()).isEmpty());
    }

    @Test
    void refusesADatabaseFromANewerVersion() throws Exception {
        Database.open(file);
        execute("PRAGMA user_version = 99");

        DatabaseException error = assertThrows(DatabaseException.class, () -> Database.open(file));

        assertTrue(error.getMessage().contains("newer version"));
    }

    @Test
    void reportsAFileThatIsNotADatabaseAndLeavesItUnchanged() throws Exception {
        Files.createDirectories(file.getParent());
        String content = "This is not a database. ".repeat(100);
        Files.writeString(file, content);

        var error = assertThrows(HistoryUnusableException.class, () -> Database.open(file));

        assertFalse(error.suggestion().isBlank());
        assertEquals(content, Files.readString(file));
    }

    @Test
    void reportsAFolderThatCannotBeCreated() throws Exception {
        Files.writeString(folder.resolve("data"), "a file where the folder should be");

        assertThrows(DatabaseException.class, () -> Database.open(file));
    }

    /** A second copy of LEAKLENS may be saving. The first one waits instead of failing. */
    @Test
    void waitsWhileAnotherProgramIsWriting() throws Exception {
        Database database = Database.open(file);
        try (Connection other = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement statement = other.createStatement()) {
            statement.execute("BEGIN IMMEDIATE");
            CompletableFuture<Void> save = CompletableFuture.runAsync(() -> {
                try {
                    addProject(database, "shop");
                } catch (DatabaseException e) {
                    throw new CompletionException(e);
                }
            });
            assertThrows(TimeoutException.class, () -> save.get(300, TimeUnit.MILLISECONDS));

            statement.execute("COMMIT");

            save.get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void refusesARawValueInTheFingerprintColumn() throws Exception {
        Database.open(file);

        SQLException error = assertThrows(SQLException.class, () -> execute("""
                INSERT INTO findings (scan_id, credential_type, relative_path, line_number,
                                      risk_score, fingerprint)
                VALUES (1, 'PASSWORD', 'a.txt', 1, 50, 'a raw password')
                """));

        assertTrue(error.getMessage().contains("CHECK constraint failed"));
    }

    @Test
    void refusesAPreviewThatIsNotMasked() throws Exception {
        Database.open(file);

        SQLException error = assertThrows(SQLException.class, () -> execute("""
                INSERT INTO findings (scan_id, credential_type, relative_path, line_number,
                                      risk_score, fingerprint, masked_preview)
                VALUES (1, 'PASSWORD', 'a.txt', 1, 50, '%s', 'a raw password')
                """.formatted("a".repeat(64))));

        assertTrue(error.getMessage().contains("CHECK constraint failed"));
    }

    private static void addProject(Database database, String name) throws DatabaseException {
        database.inTransaction(daos -> daos.projects().findOrCreate(project(name), Instant.now()));
    }

    private static Project project(String name) {
        return Project.fromDirectory(Path.of("work", name));
    }

    private Set<String> tableNames() throws SQLException {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("SELECT name FROM sqlite_schema WHERE type = 'table'")) {
            Set<String> names = new TreeSet<>();
            while (row.next()) {
                names.add(row.getString(1));
            }
            return names;
        }
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
