package com.leaklens.model;

import java.time.Instant;
import java.util.List;

/**
 * Everything done about one credential in one project, whatever files it is in.
 *
 * @param id            database key
 * @param projectId     project it belongs to
 * @param projectName   name of that project
 * @param fingerprint   keyed fingerprint of the credential
 * @param type          kind of credential
 * @param maskedPreview preview that is safe to show
 * @param events        its history, oldest first
 */
public record ExposureCase(long id, long projectId, String projectName, String fingerprint,
        CredentialType type, String maskedPreview, List<CaseEvent> events) {

    public ExposureCase {
        events = List.copyOf(events);
    }

    public CaseProgress progress() {
        return CaseProgress.of(events);
    }

    /** The case number that users see. */
    public String number() {
        return String.format("CASE-%04d", id);
    }

    public Instant openedAt() {
        return events.getFirst().createdAt();
    }

    public Instant changedAt() {
        return events.getLast().createdAt();
    }
}
