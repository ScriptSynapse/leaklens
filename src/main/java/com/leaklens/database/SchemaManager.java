package com.leaklens.database;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import com.leaklens.exception.DatabaseException;

/**
 * Creates the tables in a new database and upgrades an older one.
 *
 * <p>SQLite can keep a number, called user_version, inside the file. It is 0 in a new file and
 * is set here to the schema version, which shows how many of the scripts have already run. A new
 * database runs all of them, so it always has the same tables as an upgraded one.
 */
class SchemaManager {

    /** The script at position 0 leads to version 1, the next one to version 2, and so on. */
    private static final List<String> SCRIPTS = List.of("/database/schema.sql",
            "/database/upgrade-2.sql", "/database/upgrade-3.sql",
            "/database/upgrade-4.sql", "/database/upgrade-5.sql");

    static final int CURRENT_VERSION = SCRIPTS.size();

    /** Prepares the database in the given file. An older one is backed up beside it first. */
    void prepare(Connection connection, Path file) throws SQLException, DatabaseException {
        int version = readVersion(connection);
        if (version > CURRENT_VERSION) {
            throw new DatabaseException("The database was created by a newer version of LEAKLENS.");
        }
        if (version > 0 && version < CURRENT_VERSION) {
            backUp(connection, backupOf(file, version));
        }
        upgrade(connection, CURRENT_VERSION);
    }

    /** Runs every missing script in one transaction, so a failure leaves the database as it was. */
    void upgrade(Connection connection, int target) throws SQLException {
        Database.inTransaction(connection, () -> {
            for (int version = readVersion(connection); version < target; version++) {
                run(connection, SCRIPTS.get(version), version + 1);
            }
            return null;
        });
    }

    static Path backupOf(Path file, int version) {
        String name = file.getFileName().toString().replaceFirst("\\.db$", "");
        return file.resolveSibling(name + "-backup-v" + version + ".db");
    }

    private static void backUp(Connection connection, Path backup) throws DatabaseException {
        try {
            Database.copy(connection, backup);
        } catch (SQLException | IOException e) {
            throw new DatabaseException("Your scan history could not be backed up, so it was not "
                    + "upgraded.", e);
        }
    }

    private static int readVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA user_version")) {
            return result.getInt(1);
        }
    }

    /** These statements are fixed text from the application, with no outside values. */
    private static void run(Connection connection, String script, int newVersion)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : read(script).split(";\\s*\\R")) {
                if (!sql.isBlank()) {
                    statement.execute(sql);
                }
            }
            statement.execute("PRAGMA user_version = " + newVersion);
        }
    }

    private static String read(String script) {
        try (InputStream input = SchemaManager.class.getResourceAsStream(script)) {
            if (input == null) {
                throw new IllegalStateException("Missing application resource: " + script);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
