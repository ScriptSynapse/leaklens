package com.leaklens.database;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import com.leaklens.exception.DatabaseException;

/**
 * Creates the tables in a new database.
 *
 * <p>SQLite can keep a number, called user_version, inside the file. It is 0 in a new file and
 * is set here to the schema version, so later releases can tell which upgrades are needed.
 */
class SchemaManager {

    static final int CURRENT_VERSION = 1;

    private static final String SCHEMA = "/database/schema.sql";

    void prepare(Connection connection) throws SQLException, DatabaseException {
        int version = Database.inTransaction(connection, () -> {
            int existing = readVersion(connection);
            if (existing == 0) {
                createTables(connection);
                return CURRENT_VERSION;
            }
            return existing;
        });
        if (version > CURRENT_VERSION) {
            throw new DatabaseException("The database was created by a newer version of LEAKLENS.");
        }
    }

    private static int readVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA user_version")) {
            return result.getInt(1);
        }
    }

    /** These statements are fixed text from the application, with no outside values. */
    private static void createTables(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : readSchema().split(";\\s*\\R")) {
                if (!sql.isBlank()) {
                    statement.execute(sql);
                }
            }
            statement.execute("PRAGMA user_version = " + CURRENT_VERSION);
        }
    }

    private static String readSchema() {
        try (InputStream input = SchemaManager.class.getResourceAsStream(SCHEMA)) {
            if (input == null) {
                throw new IllegalStateException("Missing application resource: " + SCHEMA);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
