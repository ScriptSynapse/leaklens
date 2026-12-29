package com.leaklens.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.RiskFactor;

/** Stores findings together with the factors that explain their risk scores. */
public class FindingDao extends AbstractDao {

    FindingDao(Connection connection) {
        super(connection);
    }

    public void insertAll(long scanId, List<Finding> findings) throws SQLException {
        try (PreparedStatement insertFinding = prepare("""
                     INSERT INTO findings (scan_id, credential_type, relative_path, line_number,
                                           risk_score, fingerprint)
                     VALUES (?, ?, ?, ?, ?, ?)
                     """);
             PreparedStatement insertFactor = prepare("""
                     INSERT INTO risk_factors (finding_id, position, name, points, maximum, explanation)
                     VALUES (?, ?, ?, ?, ?, ?)
                     """)) {
            for (Finding finding : findings) {
                long findingId = insert(insertFinding, scanId, finding.getType().name(),
                        finding.getRelativePath(), finding.getLineNumber(), finding.getRiskScore(),
                        finding.getFingerprint());
                int position = 0;
                for (RiskFactor factor : finding.getRisk().factors()) {
                    bind(insertFactor, findingId, position++, factor.name(), factor.points(),
                            factor.maximum(), factor.explanation());
                    insertFactor.addBatch();
                }
                insertFactor.executeBatch();
            }
        }
    }

    /** Returns a scan's findings, highest risk first, with the user's latest decisions. */
    public List<Finding> findByScan(long scanId) throws SQLException {
        Map<Long, List<RiskFactor>> factors = findFactors(scanId);
        // LEFT JOIN keeps findings for which the user has not decided anything yet.
        return query("""
                SELECT findings.id, credential_type, findings.relative_path, line_number,
                       findings.fingerprint, remediations.status, remediations.note
                FROM findings
                JOIN scans ON scans.id = findings.scan_id
                LEFT JOIN remediations ON remediations.project_id = scans.project_id
                     AND remediations.fingerprint = findings.fingerprint
                     AND remediations.relative_path = findings.relative_path
                WHERE findings.scan_id = ?
                ORDER BY risk_score DESC, findings.relative_path, line_number, findings.id
                """, row -> map(row, factors), scanId);
    }

    /** Loads all factors with one query instead of one query for each finding. */
    private Map<Long, List<RiskFactor>> findFactors(long scanId) throws SQLException {
        Map<Long, List<RiskFactor>> factors = new HashMap<>();
        query("""
                SELECT finding_id, name, points, maximum, explanation
                FROM risk_factors JOIN findings ON findings.id = finding_id
                WHERE scan_id = ?
                ORDER BY finding_id, position
                """,
                row -> factors.computeIfAbsent(row.getLong("finding_id"), id -> new ArrayList<>())
                        .add(new RiskFactor(row.getString("name"), row.getInt("points"),
                                row.getInt("maximum"), row.getString("explanation"))),
                scanId);
        return factors;
    }

    private static Finding map(ResultSet row, Map<Long, List<RiskFactor>> factors)
            throws SQLException {
        Finding finding = new Finding(CredentialType.valueOf(row.getString("credential_type")),
                row.getString("relative_path"), row.getInt("line_number"),
                new RiskAssessment(factors.getOrDefault(row.getLong("id"), List.of())),
                row.getString("fingerprint"));
        String status = row.getString("status");
        if (status != null) {
            finding.setStatus(FindingStatus.valueOf(status));
            finding.setRemediationNote(row.getString("note"));
        }
        return finding;
    }
}
