package com.leaklens.service;

import java.sql.SQLException;
import java.util.List;

import com.leaklens.database.DatabaseProbe;
import com.leaklens.model.SystemCheck;

/** Verifies that the components LEAKLENS depends on are available. */
public class SystemCheckService {

    private static final int REQUIRED_JAVA_VERSION = 21;

    private final DatabaseProbe databaseProbe;

    /** The probe is passed in so that tests can substitute one that fails. */
    public SystemCheckService(DatabaseProbe databaseProbe) {
        this.databaseProbe = databaseProbe;
    }

    public List<SystemCheck> runChecks() {
        return List.of(checkJava(), checkJavaFx(), checkSqlite());
    }

    private SystemCheck checkJava() {
        boolean supported = Runtime.version().feature() >= REQUIRED_JAVA_VERSION;
        return new SystemCheck("Java runtime", supported, System.getProperty("java.version"));
    }

    private SystemCheck checkJavaFx() {
        // JavaFX sets this property when its toolkit starts.
        String version = System.getProperty("javafx.runtime.version");
        return version == null
                ? new SystemCheck("JavaFX", false, "Toolkit not started")
                : new SystemCheck("JavaFX", true, version);
    }

    private SystemCheck checkSqlite() {
        try {
            return new SystemCheck("SQLite via JDBC", true, databaseProbe.readSqliteVersion());
        } catch (SQLException e) {
            return new SystemCheck("SQLite via JDBC", false, "Connection failed: " + e.getMessage());
        }
    }
}
