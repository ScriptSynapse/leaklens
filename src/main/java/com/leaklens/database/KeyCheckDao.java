package com.leaklens.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

/** Remembers which key made the fingerprints in this database. */
public class KeyCheckDao extends AbstractDao {

    KeyCheckDao(Connection connection) {
        super(connection);
    }

    /** Returns what was saved, or nothing for a new or just upgraded database. */
    public Optional<String> find() throws SQLException {
        return query("SELECT fingerprint FROM key_check", row -> row.getString(1))
                .stream().findFirst();
    }

    public void save(String fingerprint) throws SQLException {
        update("INSERT OR REPLACE INTO key_check (id, fingerprint) VALUES (1, ?)", fingerprint);
    }

    /** Whether anything in the database can only be recognised with the key that made it. */
    public boolean hasFingerprints() throws SQLException {
        return query("""
                SELECT EXISTS (SELECT 1 FROM findings) OR EXISTS (SELECT 1 FROM remediations)
                    OR EXISTS (SELECT 1 FROM exposures) OR EXISTS (SELECT 1 FROM exposure_cases)
                """, row -> row.getBoolean(1)).getFirst();
    }
}
