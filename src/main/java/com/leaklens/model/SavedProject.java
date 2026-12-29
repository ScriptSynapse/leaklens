package com.leaklens.model;

import java.time.Instant;

/**
 * A project stored in the database.
 *
 * @param id        database key
 * @param project   the project itself
 * @param createdAt when the project was first saved
 */
public record SavedProject(long id, Project project, Instant createdAt) {
}
