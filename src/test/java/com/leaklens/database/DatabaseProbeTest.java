package com.leaklens.database;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;

class DatabaseProbeTest {

    @Test
    void connectsToSqliteAndReadsItsVersion() throws SQLException {
        String version = new DatabaseProbe().readSqliteVersion();

        assertTrue(version.startsWith("3."), () -> "Unexpected SQLite version: " + version);
    }
}
