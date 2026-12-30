package com.leaklens.model;

import java.time.Instant;

/**
 * One line of the audit log.
 *
 * @param createdAt when the change was made
 * @param action    kind of change
 * @param project   name of the project, or empty if it is no longer saved
 * @param detail    what was changed; never contains a detected value
 */
public record AuditEntry(Instant createdAt, AuditAction action, String project,
        String detail) {
}
