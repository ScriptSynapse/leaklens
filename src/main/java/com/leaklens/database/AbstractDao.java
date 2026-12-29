package com.leaklens.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared JDBC code for every DAO.
 *
 * <p>Values are always passed as parameters of a prepared statement. SQLite then treats them as
 * data, so a file name that contains SQL cannot change a query.
 */
abstract class AbstractDao {

    /** Turns the current row of a result into an object. */
    @FunctionalInterface
    interface RowMapper<T> {
        T map(ResultSet row) throws SQLException;
    }

    private final Connection connection;

    AbstractDao(Connection connection) {
        this.connection = connection;
    }

    protected final PreparedStatement prepare(String sql) throws SQLException {
        return connection.prepareStatement(sql);
    }

    protected final <T> List<T> query(String sql, RowMapper<T> mapper, Object... parameters)
            throws SQLException {
        try (PreparedStatement statement = prepare(sql)) {
            bind(statement, parameters);
            try (ResultSet row = statement.executeQuery()) {
                List<T> results = new ArrayList<>();
                while (row.next()) {
                    results.add(mapper.map(row));
                }
                return results;
            }
        }
    }

    /** Runs an INSERT, UPDATE or DELETE and returns the number of rows it changed. */
    protected final int update(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(sql)) {
            bind(statement, parameters);
            return statement.executeUpdate();
        }
    }

    /** Runs an INSERT and returns the key that SQLite gave the new row. */
    protected final long insert(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = prepare(sql)) {
            return insert(statement, parameters);
        }
    }

    /** Runs a prepared INSERT, which can be reused to add many rows quickly. */
    protected static long insert(PreparedStatement statement, Object... parameters)
            throws SQLException {
        bind(statement, parameters);
        statement.executeUpdate();
        try (ResultSet keys = statement.getGeneratedKeys()) {
            keys.next();
            return keys.getLong(1);
        }
    }

    protected static void bind(PreparedStatement statement, Object... parameters)
            throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            statement.setObject(i + 1, parameters[i]); // JDBC counts parameters from 1.
        }
    }
}
