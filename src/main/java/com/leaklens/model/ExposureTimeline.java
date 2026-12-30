package com.leaklens.model;

import java.util.List;
import java.util.Optional;

/**
 * Everything the examined commits and files say about one credential.
 *
 * @param fingerprint   keyed fingerprint that identifies the credential
 * @param type          kind of credential
 * @param maskedPreview preview that is safe to show
 * @param events        what happened to it, oldest first
 * @param commits       number of commits whose files contain it
 * @param lastSeenIn    newest commit that contains it
 * @param refs          branches, tags and other names that lead to it
 * @param current       where it is in the files on disk, including changes without a commit
 */
public record ExposureTimeline(String fingerprint, CredentialType type, String maskedPreview,
        List<ExposureEvent> events, int commits, Optional<GitCommit> lastSeenIn,
        List<RefExposure> refs, List<CodeLocation> current) {

    public ExposureTimeline {
        events = List.copyOf(events);
        refs = List.copyOf(refs);
        current = List.copyOf(current);
    }

    /** Whether the files on disk contain it now. */
    public boolean inCurrentFiles() {
        return !current.isEmpty();
    }

    /** Whether a commit that can still be reached contains it, even if no current file does. */
    public boolean inHistory() {
        return commits > 0;
    }

    /** The first event, which is also the earliest known appearance. */
    public Optional<ExposureEvent> firstSeen() {
        return events.stream().findFirst();
    }
}
