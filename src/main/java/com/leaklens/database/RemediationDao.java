package com.leaklens.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;

import com.leaklens.model.Finding;
import com.leaklens.model.FindingStatus;

/**
 * Stores what the user decided about findings. {@link FindingDao} reads the decisions back
 * together with the findings they belong to.
 */
public class RemediationDao extends AbstractDao {

    RemediationDao(Connection connection) {
        super(connection);
    }

    /** Adds the decision, or replaces the earlier one for the same secret in the same file. */
    public void save(long projectId, Finding finding, FindingStatus status, String note, Instant now)
            throws SQLException {
        update("""
                INSERT INTO remediations (project_id, fingerprint, relative_path, status, note,
                                          updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (project_id, fingerprint, relative_path) DO UPDATE
                SET status = excluded.status, note = excluded.note, updated_at = excluded.updated_at
                """, projectId, finding.getFingerprint(), finding.getRelativePath(), status.name(),
                note, now.toEpochMilli());
    }
}
