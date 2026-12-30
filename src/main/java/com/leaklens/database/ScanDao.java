package com.leaklens.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.leaklens.model.ScanResult;
import com.leaklens.model.ScanStatus;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;

/** Stores the history of scans. */
public class ScanDao extends AbstractDao {

    private static final String SELECT = """
            SELECT scans.id, project_id, projects.name AS project_name, status, started_at,
                   finished_at, files_scanned, files_skipped, bytes_scanned, ignored_candidates
            FROM scans JOIN projects ON projects.id = scans.project_id
            """;
    private static final String NEWEST_FIRST = " ORDER BY finished_at DESC, scans.id DESC";

    ScanDao(Connection connection) {
        super(connection);
    }

    public long insert(long projectId, ScanResult result) throws SQLException {
        return insert(projectId, ScanStatus.COMPLETED, result.startedAt(), result.finishedAt(),
                result.discovery().files().size(), result.discovery().skipped().size(),
                result.discovery().totalBytes(), result.ignoredCandidates());
    }

    /** Stores a scan that was stopped, for which only the number of analysed files is known. */
    public long insertUnfinished(long projectId, ScanStatus status, Instant startedAt,
            Instant finishedAt, int filesAnalysed) throws SQLException {
        return insert(projectId, status, startedAt, finishedAt, filesAnalysed, 0, 0, 0);
    }

    private long insert(long projectId, ScanStatus status, Instant startedAt, Instant finishedAt,
            int filesScanned, int filesSkipped, long bytesScanned, int ignoredCandidates)
            throws SQLException {
        return insert("""
                INSERT INTO scans (project_id, status, started_at, finished_at, files_scanned,
                                   files_skipped, bytes_scanned, ignored_candidates)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, projectId, status.name(), startedAt.toEpochMilli(), finishedAt.toEpochMilli(),
                filesScanned, filesSkipped, bytesScanned, ignoredCandidates);
    }

    public Optional<ScanSummary> findById(long id) throws SQLException {
        return query(SELECT + "WHERE scans.id = ?", this::map, id).stream().findFirst();
    }

    /** Returns every completed scan of one project, newest first. */
    public List<ScanSummary> findByProject(long projectId) throws SQLException {
        return query(SELECT + "WHERE status = 'COMPLETED' AND project_id = ?" + NEWEST_FIRST,
                this::map, projectId);
    }

    /** Returns the latest completed scans of all projects, newest first. */
    public List<ScanSummary> findRecent(int limit) throws SQLException {
        return query(SELECT + "WHERE status = 'COMPLETED'" + NEWEST_FIRST + " LIMIT ?",
                this::map, limit);
    }

    /** Counts the completed scans of all projects. */
    public int countCompleted() throws SQLException {
        return query("SELECT COUNT(*) FROM scans WHERE status = 'COMPLETED'",
                row -> row.getInt(1)).getFirst();
    }

    /** Returns the latest scans of all projects, however they ended, newest first. */
    public List<ScanSummary> findRecentWithUnfinished(int limit) throws SQLException {
        return query(SELECT + NEWEST_FIRST + " LIMIT ?", this::map, limit);
    }

    /** Returns the newest completed scan of each project. */
    public List<ScanSummary> findLatestOfEachProject() throws SQLException {
        return query(SELECT + """
                WHERE scans.id = (SELECT newest.id FROM scans newest
                                  WHERE newest.project_id = scans.project_id
                                        AND newest.status = 'COMPLETED'
                                  ORDER BY newest.finished_at DESC, newest.id DESC LIMIT 1)
                """ + NEWEST_FIRST, this::map);
    }

    /** Also deletes the scan's findings, through foreign keys. */
    public boolean delete(long id) throws SQLException {
        return update("DELETE FROM scans WHERE id = ?", id) > 0;
    }

    private ScanSummary map(ResultSet row) throws SQLException {
        long id = row.getLong("id");
        return new ScanSummary(id, row.getLong("project_id"), row.getString("project_name"),
                ScanStatus.valueOf(row.getString("status")),
                Instant.ofEpochMilli(row.getLong("started_at")),
                Instant.ofEpochMilli(row.getLong("finished_at")),
                row.getInt("files_scanned"), row.getInt("files_skipped"),
                row.getLong("bytes_scanned"), row.getInt("ignored_candidates"),
                countBySeverity(id));
    }

    /** SQL counts each score, and Severity decides the band, so the limits exist only once. */
    private Map<Severity, Integer> countBySeverity(long scanId) throws SQLException {
        Map<Severity, Integer> counts = new EnumMap<>(Severity.class);
        for (Severity severity : Severity.values()) {
            counts.put(severity, 0);
        }
        query("SELECT risk_score, COUNT(*) AS total FROM findings WHERE scan_id = ? GROUP BY risk_score",
                row -> counts.merge(Severity.fromScore(row.getInt("risk_score")),
                        row.getInt("total"), Integer::sum),
                scanId);
        return counts;
    }
}
