package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;

import com.leaklens.database.DatabaseProbe;
import com.leaklens.model.SystemCheck;

class SystemCheckServiceTest {

    @Test
    void reportsJavaAndSqliteAsReady() {
        SystemCheckService service = new SystemCheckService(new DatabaseProbe());

        assertTrue(find(service, "Java runtime").passed());
        assertTrue(find(service, "SQLite via JDBC").passed());
    }

    @Test
    void reportsDatabaseFailureInsteadOfCrashing() {
        DatabaseProbe failingProbe = new DatabaseProbe() {
            @Override
            public String readSqliteVersion() throws SQLException {
                throw new SQLException("driver unavailable");
            }
        };

        SystemCheck result = find(new SystemCheckService(failingProbe), "SQLite via JDBC");

        assertFalse(result.passed());
        assertEquals("Connection failed: driver unavailable", result.detail());
    }

    private static SystemCheck find(SystemCheckService service, String name) {
        return service.runChecks().stream()
                .filter(check -> check.name().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
