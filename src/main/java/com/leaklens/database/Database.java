package com.leaklens.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

import com.leaklens.exception.DatabaseException;

/**
 * The local SQLite database file.
 *
 * <p>Every use runs in its own transaction with its own connection. Either all of its changes
 * are saved, or none of them are.
 */
public class Database {

    /** Work to run in one transaction. */
    @FunctionalInterface
    public interface Work<T> {
        T run(Daos daos) throws SQLException;
    }

    private final Path file;

    private Database(Path file) {
        this.file = file;
    }

    /** Opens the database used by the application, creating it the first time. */
    public static Database openInUserHome() throws DatabaseException {
        return open(Path.of(System.getProperty("user.home"), ".leaklens", "leaklens.db"));
    }

    /** Opens a database file, creating it and its tables if necessary. */
    public static Database open(Path file) throws DatabaseException {
        Database database = new Database(file.toAbsolutePath());
        try {
            Files.createDirectories(database.file.getParent());
        } catch (IOException e) {
            throw new DatabaseException("The database folder cannot be created: "
                    + database.file.getParent(), e);
        }
        try (Connection connection = database.connect()) {
            new SchemaManager().prepare(connection);
        } catch (SQLException e) {
            throw new DatabaseException("The database cannot be opened: " + database.file, e);
        }
        return database;
    }

    /** Runs the work and saves its changes, or undoes all of them if anything fails. */
    public <T> T inTransaction(Work<T> work) throws DatabaseException {
        try (Connection connection = connect()) {
            return inTransaction(connection, () -> work.run(new Daos(connection)));
        } catch (SQLException e) {
            throw new DatabaseException("The database could not complete the operation.", e);
        }
    }

    @FunctionalInterface
    interface SqlAction<T> {
        T run() throws SQLException;
    }

    static <T> T inTransaction(Connection connection, SqlAction<T> action) throws SQLException {
        connection.setAutoCommit(false);
        boolean committed = false;
        try {
            T result = action.run();
            connection.commit();
            committed = true;
            return result;
        } finally {
            // Also runs for unexpected errors, so a half-finished change is never kept.
            if (!committed) {
                connection.rollback();
            }
        }
    }

    private Connection connect() throws SQLException {
        Properties settings = new Properties();
        // SQLite ignores foreign keys unless each connection asks for them.
        settings.setProperty("foreign_keys", "true");
        // If another copy of LEAKLENS is saving, wait up to five seconds instead of failing.
        settings.setProperty("busy_timeout", "5000");
        // Reserve the right to write at the start, so two transactions cannot block each other.
        settings.setProperty("transaction_mode", "IMMEDIATE");
        return DriverManager.getConnection("jdbc:sqlite:" + file, settings);
    }
}
