package com.leaklens.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

import com.leaklens.model.AuditAction;
import com.leaklens.model.AuditEntry;

/** Stores the audit log. Entries can be added and read, but not changed. */
public class AuditLogDao extends AbstractDao {

    /** LEFT JOIN keeps the entries of projects that were deleted. */
    private static final String SELECT = """
            SELECT audit_logs.created_at, action, detail,
                coalesce(projects.name, '') AS project_name
            FROM audit_logs LEFT JOIN projects ON projects.id = audit_logs.project_id
            """;
    private static final String NEWEST_FIRST = " ORDER BY audit_logs.id DESC LIMIT ?";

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
        return query(SELECT + NEWEST_FIRST, AuditLogDao::map, limit);
    }

    /** Returns the latest entries about one kind of change, newest first. */
    public List<AuditEntry> findRecent(AuditAction action, int limit) throws SQLException {
        return query(SELECT + "WHERE action = ?" + NEWEST_FIRST, AuditLogDao::map,
                action.name(), limit);
    }

    private static AuditEntry map(ResultSet row) throws SQLException {
        return new AuditEntry(Instant.ofEpochMilli(row.getLong("created_at")),
                AuditAction.valueOf(row.getString("action")), row.getString("project_name"),
                row.getString("detail"));
    }
}
