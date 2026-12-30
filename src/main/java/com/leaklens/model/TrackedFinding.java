package com.leaklens.model;

import java.time.Instant;
import java.util.Optional;

/**
 * One secret in one file, followed through all scans of its project.
 *
 * @param latest        the finding, as reported by the latest scan that found it
 * @param sightings     when it was found
 * @param stillDetected whether the project's newest scan found it
 * @param decidedAt     when the user last changed its status or note, if ever
 */
public record TrackedFinding(ScannedFinding latest, Sightings sightings, boolean stillDetected,
        Optional<Instant> decidedAt) {

    public Finding finding() {
        return latest.finding();
    }

    /**
     * Whether a scan found this secret again after the user marked it as resolved. The old value
     * may have been replaced, but it is still in the file and needs another look.
     */
    public boolean foundAfterResolving() {
        return finding().getStatus() == FindingStatus.RESOLVED && stillDetected
                && decidedAt.isPresent() && sightings.lastSeen().isAfter(decidedAt.get());
    }

    /** Whether it left the project while its status still says that work is needed. */
    public boolean goneButOpen() {
        return !stillDetected && finding().getStatus().needsAction();
    }
}
