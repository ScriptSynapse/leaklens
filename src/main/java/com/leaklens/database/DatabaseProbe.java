package com.leaklens.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Confirms that the SQLite JDBC driver loads and can execute a query. */
public class DatabaseProbe {

    /** An in-memory database: it creates no file and disappears when closed. */
    private static final String IN_MEMORY_URL = "jdbc:sqlite::memory:";

    /**
     * Returns the version of the bundled SQLite engine.
     *
     * @throws SQLException if the driver is missing or the query fails
     */
    public String readSqliteVersion() throws SQLException {
        // try-with-resources closes all three objects, even when an exception is thrown.
        try (Connection connection = DriverManager.getConnection(IN_MEMORY_URL);
             PreparedStatement statement = connection.prepareStatement("SELECT sqlite_version()");
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) {
                throw new SQLException("SQLite returned no version");
            }
            return result.getString(1);
        }
    }
}
