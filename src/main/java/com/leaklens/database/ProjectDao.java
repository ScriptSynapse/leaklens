package com.leaklens.database;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.leaklens.model.Project;
import com.leaklens.model.SavedProject;

/** Stores projects. A folder is only ever stored once. */
public class ProjectDao extends AbstractDao {

    private static final String SELECT = "SELECT id, name, root_directory, created_at FROM projects ";

    ProjectDao(Connection connection) {
        super(connection);
    }

    /** Saves the project unless its folder is already known, and returns the stored project. */
    public SavedProject findOrCreate(Project project, Instant now) throws SQLException {
        String rootDirectory = project.rootDirectory().toString();
        update("""
                INSERT INTO projects (name, root_directory, created_at) VALUES (?, ?, ?)
                ON CONFLICT (root_directory) DO NOTHING
                """, project.name(), rootDirectory, now.toEpochMilli());
        return query(SELECT + "WHERE root_directory = ?", ProjectDao::map, rootDirectory).getFirst();
    }

    public List<SavedProject> findAll() throws SQLException {
        return query(SELECT + "ORDER BY name COLLATE NOCASE, id", ProjectDao::map);
    }

    public Optional<SavedProject> findByRoot(Path rootDirectory) throws SQLException {
        return query(SELECT + "WHERE root_directory = ?", ProjectDao::map,
                rootDirectory.toString()).stream().findFirst();
    }

    public Optional<SavedProject> findById(long id) throws SQLException {
        return query(SELECT + "WHERE id = ?", ProjectDao::map, id).stream().findFirst();
    }

    /** Also deletes the project's scans, findings and remediations, through foreign keys. */
    public boolean delete(long id) throws SQLException {
        return update("DELETE FROM projects WHERE id = ?", id) > 0;
    }

    private static SavedProject map(ResultSet row) throws SQLException {
        return new SavedProject(row.getLong("id"),
                new Project(row.getString("name"), Path.of(row.getString("root_directory"))),
                Instant.ofEpochMilli(row.getLong("created_at")));
    }

    /** Returns the fingerprint of every secret that was ever found in a project. */
    public Set<String> findFingerprints(long projectId) throws SQLException {
        return new HashSet<>(query("""
                SELECT fingerprint FROM findings JOIN scans ON scans.id = scan_id
                WHERE project_id = ?
                UNION SELECT fingerprint FROM exposure_cases WHERE project_id = ?
                """, row -> row.getString(1), projectId, projectId));
    }
}
