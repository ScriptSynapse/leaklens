package com.leaklens.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

import com.leaklens.model.AuditAction;
import com.leaklens.model.AuditEntry;

/** Stores the audit log. Entries can be added and read, but not changed. */
public class AuditLogDao extends AbstractDao {

    AuditLogDao(Connection connection) {
        super(connection);
    }

    /** @param projectId project the change belongs to, or null if it no longer exists */
    public void insert(Long projectId, AuditAction action, String detail, Instant now)
            throws SQLException {
        update("INSERT INTO audit_logs (project_id, action, detail, created_at) VALUES (?, ?, ?, ?)",
                projectId, action.name(), detail, now.toEpochMilli());
    }

    /** Returns the latest entries, newest first. */
    public List<AuditEntry> findRecent(int limit) throws SQLException {
        return query("SELECT created_at, action, detail FROM audit_logs ORDER BY id DESC LIMIT ?",
                row -> new AuditEntry(Instant.ofEpochMilli(row.getLong("created_at")),
                        AuditAction.valueOf(row.getString("action")), row.getString("detail")),
                limit);
    }
}
