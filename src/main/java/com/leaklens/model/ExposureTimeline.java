package com.leaklens.model;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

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
 * @param riskScore     highest score of its findings in the current files, if there are any
 */
public record ExposureTimeline(String fingerprint, CredentialType type, String maskedPreview,
        List<ExposureEvent> events, int commits, Optional<GitCommit> lastSeenIn,
        List<RefExposure> refs, List<CodeLocation> current, Optional<Integer> riskScore) {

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

    /** Every file that contains or contained it, with the current ones first. */
    public List<String> paths() {
        Set<String> paths = new LinkedHashSet<>();
        current.forEach(location -> paths.add(location.relativePath()));
        events.forEach(event -> paths.add(event.relativePath()));
        return List.copyOf(paths);
    }

    /** A short ID, which cannot be used to test guesses because the key is not known. */
    public String reference() {
        return fingerprint.substring(0, 8);
    }

    /** The first event, which is also the earliest known appearance. */
    public Optional<ExposureEvent> firstSeen() {
        return events.stream().findFirst();
    }
}
