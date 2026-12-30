package com.leaklens.database;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.leaklens.model.CaseEvent;
import com.leaklens.model.CaseEventKind;
import com.leaklens.model.CheckResult;
import com.leaklens.model.CredentialType;
import com.leaklens.model.ExposureCase;

/** Stores cases. Their events can be added, but never changed or removed one by one. */
public class CaseDao extends AbstractDao {

    private static final String SELECT = """
            SELECT exposure_cases.*, projects.name AS project_name
            FROM exposure_cases JOIN projects ON projects.id = project_id
            """;

    CaseDao(Connection connection) {
        super(connection);
    }

    public long insert(long projectId, String fingerprint, CredentialType type,
            String maskedPreview) throws SQLException {
        return insert("""
                INSERT INTO exposure_cases (project_id, fingerprint, credential_type, masked_preview)
                VALUES (?, ?, ?, ?)
                """, projectId, fingerprint, type.name(), maskedPreview);
    }

    public void addEvent(long caseId, CaseEvent event) throws SQLException {
        update("""
                INSERT INTO case_events (case_id, kind, by_user, current_result, history_result,
                                         detail, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, caseId, event.kind().name(), event.byUser() ? 1 : 0,
                event.current().map(Enum::name).orElse(null),
                event.history().map(Enum::name).orElse(null), event.detail(),
                event.createdAt().toEpochMilli());
    }

    public List<ExposureCase> findByProject(long projectId) throws SQLException {
        Map<Long, List<CaseEvent>> events = new HashMap<>();
        query("""
                SELECT case_events.* FROM case_events
                JOIN exposure_cases ON exposure_cases.id = case_id
                WHERE project_id = ? ORDER BY case_events.id
                """, row -> events.computeIfAbsent(row.getLong("case_id"),
                        id -> new ArrayList<>()).add(mapEvent(row)), projectId);
        return query(SELECT + "WHERE project_id = ? ORDER BY exposure_cases.id",
                row -> map(row, events.get(row.getLong("id"))), projectId);
    }

    public Optional<ExposureCase> findById(long id) throws SQLException {
        List<CaseEvent> events = query("SELECT * FROM case_events WHERE case_id = ? ORDER BY id",
                CaseDao::mapEvent, id);
        return query(SELECT + "WHERE exposure_cases.id = ?", row -> map(row, events), id)
                .stream().findFirst();
    }

    private static ExposureCase map(ResultSet row, List<CaseEvent> events) throws SQLException {
        return new ExposureCase(row.getLong("id"), row.getLong("project_id"),
                row.getString("project_name"), row.getString("fingerprint"),
                CredentialType.valueOf(row.getString("credential_type")),
                row.getString("masked_preview"), events);
    }

    private static CaseEvent mapEvent(ResultSet row) throws SQLException {
        return new CaseEvent(CaseEventKind.valueOf(row.getString("kind")),
                row.getInt("by_user") == 1, toResult(row.getString("current_result")),
                toResult(row.getString("history_result")), row.getString("detail"),
                Instant.ofEpochMilli(row.getLong("created_at")));
    }

    private static Optional<CheckResult> toResult(String name) {
        return Optional.ofNullable(name).map(CheckResult::valueOf);
    }
}
