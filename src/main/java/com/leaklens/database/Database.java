package com.leaklens.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;
import java.util.Set;

import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;
import org.sqlite.SQLiteOpenMode;

import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.HistoryUnusableException;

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

    private static final Set<SQLiteErrorCode> DAMAGED = Set.of(SQLiteErrorCode.SQLITE_CORRUPT,
            SQLiteErrorCode.SQLITE_NOTADB, SQLiteErrorCode.SQLITE_CORRUPT_INDEX,
            SQLiteErrorCode.SQLITE_CORRUPT_SEQUENCE, SQLiteErrorCode.SQLITE_CORRUPT_VTAB);

    private final Path file;

    private Database(Path file) {
        this.file = file;
    }

    /**
     * Opens a database file, creating it and its tables if necessary.
     *
     * @throws HistoryUnusableException if the file is damaged. It is not changed then
     */
    public static Database open(Path file) throws DatabaseException, HistoryUnusableException {
        Database database = new Database(file.toAbsolutePath());
        try {
            Files.createDirectories(database.file.getParent());
        } catch (IOException e) {
            throw new DatabaseException("The database folder cannot be created: "
                    + database.file.getParent(), e);
        }
        try (Connection connection = database.connect()) {
            // Before anything else, so that damage is never copied into the only backup.
            check(connection, database.file);
            new SchemaManager().prepare(connection, database.file);
        } catch (SQLException e) {
            if (e instanceof SQLiteException problem && DAMAGED.contains(problem.getResultCode())) {
                throw damaged(database.file, e);
            }
            throw new DatabaseException("The database cannot be opened: " + database.file, e);
        }
        return database;
    }

    /** Finds damage now. Otherwise it would only show later, on whichever screen reads it. */
    private static void check(Connection connection, Path file)
            throws SQLException, HistoryUnusableException {
        try (PreparedStatement statement = connection.prepareStatement("PRAGMA quick_check(1)");
             ResultSet result = statement.executeQuery()) {
            if (!result.next() || !result.getString(1).equals("ok")) {
                throw damaged(file, null);
            }
        }
    }

    private static HistoryUnusableException damaged(Path file, SQLException cause) {
        return new HistoryUnusableException("The scan history is damaged: " + file, cause);
    }

    /** Copies a database file. The original is opened for reading only. */
    public static void copy(Path source, Path target) throws DatabaseException {
        Properties settings = new Properties();
        settings.setProperty("open_mode", String.valueOf(SQLiteOpenMode.READONLY.flag));
        settings.setProperty("busy_timeout", "5000");
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + source.toAbsolutePath(), settings)) {
            copy(connection, target);
        } catch (SQLException | IOException e) {
            throw new DatabaseException("The scan history could not be copied from " + source, e);
        }
    }

    /**
     * Copies a database as it is at one moment. Copying the file itself could catch another
     * program halfway through a change.
     */
    static void copy(Connection source, Path target) throws SQLException, IOException {
        // The target only gets its name once it is complete.
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        Files.deleteIfExists(temporary);
        try (PreparedStatement statement = source.prepareStatement("VACUUM INTO ?")) {
            statement.setString(1, temporary.toString());
            statement.execute();
        }
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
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
