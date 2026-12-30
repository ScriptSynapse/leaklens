package com.leaklens.database;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.leaklens.analysis.KnownCredential;
import com.leaklens.model.CodeLocation;
import com.leaklens.model.CredentialType;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureEventKind;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.GitCommit;
import com.leaklens.model.GitRef;
import com.leaklens.model.GitRefKind;
import com.leaklens.model.HistoryGap;
import com.leaklens.model.Investigation;
import com.leaklens.model.InvestigationScope;
import com.leaklens.model.Project;
import com.leaklens.model.RefExposure;
import com.leaklens.model.SavedInvestigation;

/** Stores investigations with all of their evidence. */
public class InvestigationDao extends AbstractDao {

    /** Cannot occur in a folder name or file type on Windows, and separates them in one column. */
    private static final String SEPARATOR = "|";

    InvestigationDao(Connection connection) {
        super(connection);
    }

    public long insert(long projectId, Investigation investigation) throws SQLException {
        InvestigationScope scope = investigation.scope();
        long id = insert("""
                INSERT INTO investigations (project_id, started_at, finished_at, extensions,
                                            excluded_directories, max_file_size, head_branch,
                                            commits, versions)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, projectId, investigation.startedAt().toEpochMilli(),
                investigation.finishedAt().toEpochMilli(),
                String.join(SEPARATOR, scope.extensions()),
                String.join(SEPARATOR, scope.excludedDirectories()), scope.maxFileSizeBytes(),
                investigation.headBranch(), investigation.commits(), investigation.versions());
        for (Map.Entry<HistoryGap, Integer> gap : investigation.gaps().entrySet()) {
            update("INSERT INTO investigation_gaps (investigation_id, reason, amount) VALUES (?, ?, ?)",
                    id, gap.getKey().name(), gap.getValue());
        }
        Map<String, Long> commits = insertCommits(id, investigation.timelines());
        insertTimelines(id, investigation.timelines(), commits);
        return id;
    }

    private Map<String, Long> insertCommits(long id, List<ExposureTimeline> timelines)
            throws SQLException {
        Map<String, Long> ids = new HashMap<>();
        try (PreparedStatement statement = prepare("""
                INSERT INTO git_commits (investigation_id, hash, parents, author_name,
                                         author_email, authored_at, committed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            for (ExposureTimeline timeline : timelines) {
                List<GitCommit> commits = new ArrayList<>(
                        timeline.events().stream().map(ExposureEvent::commit).toList());
                timeline.lastSeenIn().ifPresent(commits::add);
                for (GitCommit commit : commits) {
                    if (!ids.containsKey(commit.hash())) {
                        ids.put(commit.hash(), insert(statement, id, commit.hash(),
                                String.join(" ", commit.parents()), commit.authorName(),
                                commit.authorEmail(), toMillis(commit.authoredAt()),
                                toMillis(commit.committedAt())));
                    }
                }
            }
        }
        return ids;
    }

    private void insertTimelines(long id, List<ExposureTimeline> timelines,
            Map<String, Long> commits) throws SQLException {
        try (PreparedStatement insertExposure = prepare("""
                     INSERT INTO exposures (investigation_id, fingerprint, credential_type,
                                            masked_preview, commits, last_commit_id,
                                            risk_score)
                     VALUES (?, ?, ?, ?, ?, ?, ?)
                     """);
             PreparedStatement insertEvent = prepare("""
                     INSERT INTO exposure_events (exposure_id, position, commit_id, kind,
                                                  relative_path, previous_path, line_number,
                                                  occurrences, by_value, blob)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                     """);
             PreparedStatement insertRef = prepare("""
                     INSERT INTO exposure_refs (exposure_id, position, name, kind, commit_hash, at_tip)
                     VALUES (?, ?, ?, ?, ?, ?)
                     """);
             PreparedStatement insertLocation = prepare("""
                     INSERT INTO exposure_locations (exposure_id, position, relative_path, line_number,
                                                     by_value)
                     VALUES (?, ?, ?, ?, ?)
                     """)) {
            for (ExposureTimeline timeline : timelines) {
                long exposure = insert(insertExposure, id, timeline.fingerprint(),
                        timeline.type().name(), timeline.maskedPreview(), timeline.commits(),
                        timeline.lastSeenIn().map(commit -> commits.get(commit.hash())).orElse(null),
                        timeline.riskScore().orElse(null));
                int position = 0;
                for (ExposureEvent event : timeline.events()) {
                    addToBatch(insertEvent, exposure, position++, commits.get(event.commit().hash()),
                            event.kind().name(), event.relativePath(), event.previousPath(),
                            event.lineNumber(), event.occurrences(), event.byValue() ? 1 : 0,
                            event.blob());
                }
                position = 0;
                for (RefExposure ref : timeline.refs()) {
                    addToBatch(insertRef, exposure, position++, ref.ref().name(),
                            ref.ref().kind().name(), ref.ref().commit(), ref.atTip() ? 1 : 0);
                }
                position = 0;
                for (CodeLocation location : timeline.current()) {
                    addToBatch(insertLocation, exposure, position++, location.relativePath(),
                            location.lineNumber(), location.byValue() ? 1 : 0);
                }
                insertEvent.executeBatch();
                insertRef.executeBatch();
                insertLocation.executeBatch();
            }
        }
    }

    private static void addToBatch(PreparedStatement statement, Object... values)
            throws SQLException {
        bind(statement, values);
        statement.addBatch();
    }

    /** Returns every credential that any investigation of a project has seen. */
    public Map<String, KnownCredential> findKnown(long projectId) throws SQLException {
        Map<String, KnownCredential> known = new HashMap<>();
        query("""
                SELECT fingerprint, credential_type, masked_preview
                FROM exposures JOIN investigations ON investigations.id = investigation_id
                WHERE project_id = ? ORDER BY exposures.id
                """, row -> known.put(row.getString("fingerprint"), new KnownCredential(
                        CredentialType.valueOf(row.getString("credential_type")),
                        row.getString("masked_preview"))), projectId);
        return known;
    }

    /** Returns what was searched each time a credential was found, for every credential. */
    public Map<String, Set<InvestigationScope>> findScopes(long projectId) throws SQLException {
        Map<String, Set<InvestigationScope>> scopes = new HashMap<>();
        query("""
                SELECT DISTINCT fingerprint, extensions, excluded_directories, max_file_size
                FROM exposures JOIN investigations ON investigations.id = investigation_id
                WHERE project_id = ?
                """, row -> scopes.computeIfAbsent(row.getString("fingerprint"),
                        key -> new HashSet<>()).add(mapScope(row)), projectId);
        return scopes;
    }

    /** Returns the newest investigation that found a credential. */
    public Optional<SavedInvestigation> findLatest(long projectId, String fingerprint)
            throws SQLException {
        List<Long> ids = query("""
                SELECT investigations.id FROM investigations
                JOIN exposures ON investigation_id = investigations.id
                WHERE project_id = ? AND fingerprint = ?
                ORDER BY finished_at DESC, investigations.id DESC LIMIT 1
                """, row -> row.getLong("id"), projectId, fingerprint);
        return ids.isEmpty() ? Optional.empty() : findById(ids.getFirst());
    }

    /** Returns the newest investigation of a project, with all of its evidence. */
    public Optional<SavedInvestigation> findLatest(long projectId) throws SQLException {
        List<Long> ids = query("""
                SELECT id FROM investigations WHERE project_id = ?
                ORDER BY finished_at DESC, id DESC LIMIT 1
                """, row -> row.getLong("id"), projectId);
        return ids.isEmpty() ? Optional.empty() : findById(ids.getFirst());
    }

    /** Returns the projects that have been investigated. */
    public List<Long> findProjectIds() throws SQLException {
        return query("SELECT DISTINCT project_id FROM investigations",
                row -> row.getLong("project_id"));
    }

    public Optional<SavedInvestigation> findById(long id) throws SQLException {
        Map<HistoryGap, Integer> gaps = new EnumMap<>(HistoryGap.class);
        query("SELECT reason, amount FROM investigation_gaps WHERE investigation_id = ?",
                row -> gaps.put(HistoryGap.valueOf(row.getString("reason")), row.getInt("amount")),
                id);
        List<ExposureTimeline> timelines = findTimelines(id);
        return query("""
                SELECT investigations.*, projects.name, projects.root_directory
                FROM investigations JOIN projects ON projects.id = project_id
                WHERE investigations.id = ?
                """, row -> new SavedInvestigation(id, map(row, gaps, timelines)), id)
                .stream().findFirst();
    }

    private static Investigation map(ResultSet row, Map<HistoryGap, Integer> gaps,
            List<ExposureTimeline> timelines) throws SQLException {
        return new Investigation(
                new Project(row.getString("name"), Path.of(row.getString("root_directory"))),
                Instant.ofEpochMilli(row.getLong("started_at")),
                Instant.ofEpochMilli(row.getLong("finished_at")),
                mapScope(row),
                row.getString("head_branch"), row.getInt("commits"), row.getInt("versions"),
                gaps, timelines);
    }

    private static InvestigationScope mapScope(ResultSet row) throws SQLException {
        return new InvestigationScope(split(row.getString("extensions")),
                split(row.getString("excluded_directories")), row.getLong("max_file_size"));
    }

    private List<ExposureTimeline> findTimelines(long id) throws SQLException {
        Map<Long, GitCommit> commits = new HashMap<>();
        query("SELECT * FROM git_commits WHERE investigation_id = ?",
                row -> commits.put(row.getLong("id"), mapCommit(row)), id);
        Map<Long, List<ExposureEvent>> events = new HashMap<>();
        query("""
                SELECT exposure_events.* FROM exposure_events
                JOIN exposures ON exposures.id = exposure_id
                WHERE investigation_id = ? ORDER BY exposure_id, position
                """, row -> group(events, row).add(new ExposureEvent(
                        ExposureEventKind.valueOf(row.getString("kind")),
                        commits.get(row.getLong("commit_id")), row.getString("relative_path"),
                        row.getString("previous_path"), row.getInt("line_number"),
                        row.getInt("occurrences"), row.getInt("by_value") == 1,
                        row.getString("blob"))), id);
        Map<Long, List<RefExposure>> refs = new HashMap<>();
        query("""
                SELECT exposure_refs.* FROM exposure_refs
                JOIN exposures ON exposures.id = exposure_id
                WHERE investigation_id = ? ORDER BY exposure_id, position
                """, row -> group(refs, row).add(new RefExposure(new GitRef(row.getString("name"),
                        GitRefKind.valueOf(row.getString("kind")), row.getString("commit_hash")),
                        row.getInt("at_tip") == 1)), id);
        Map<Long, List<CodeLocation>> locations = new HashMap<>();
        query("""
                SELECT exposure_locations.* FROM exposure_locations
                JOIN exposures ON exposures.id = exposure_id
                WHERE investigation_id = ? ORDER BY exposure_id, position
                """, row -> group(locations, row).add(new CodeLocation(
                        row.getString("relative_path"), row.getInt("line_number"),
                        row.getInt("by_value") == 1)), id);
        return query("SELECT * FROM exposures WHERE investigation_id = ? ORDER BY fingerprint", row -> {
            long exposure = row.getLong("id");
            return new ExposureTimeline(row.getString("fingerprint"),
                    CredentialType.valueOf(row.getString("credential_type")),
                    row.getString("masked_preview"), events.getOrDefault(exposure, List.of()),
                    row.getInt("commits"),
                    Optional.ofNullable(commits.get(row.getLong("last_commit_id"))),
                    refs.getOrDefault(exposure, List.of()),
                    locations.getOrDefault(exposure, List.of()),
                    Optional.ofNullable((Integer) row.getObject("risk_score")));
        }, id);
    }

    private static <T> List<T> group(Map<Long, List<T>> groups, ResultSet row) throws SQLException {
        return groups.computeIfAbsent(row.getLong("exposure_id"), id -> new ArrayList<>());
    }

    private static GitCommit mapCommit(ResultSet row) throws SQLException {
        String parents = row.getString("parents");
        return new GitCommit(row.getString("hash"),
                parents.isEmpty() ? List.of() : List.of(parents.split(" ")),
                row.getString("author_name"), row.getString("author_email"),
                toTime(row, "authored_at"), toTime(row, "committed_at"));
    }

    private static Object toMillis(Optional<Instant> time) {
        return time.map(Instant::toEpochMilli).orElse(null);
    }

    private static Optional<Instant> toTime(ResultSet row, String column) throws SQLException {
        long millis = row.getLong(column);
        return row.wasNull() ? Optional.empty() : Optional.of(Instant.ofEpochMilli(millis));
    }

    private static Set<String> split(String text) {
        return text.isEmpty() ? Set.of()
                : new HashSet<>(List.of(text.split("\\" + SEPARATOR)));
    }
}
