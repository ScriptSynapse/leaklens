package com.leaklens.model;

import java.time.Instant;

/**
 * When a project's scans saw one secret.
 *
 * @param firstSeen  time of the first scan that found it
 * @param lastSeen   time of the latest scan that found it
 * @param lastScanId the latest scan that found it
 * @param scans      number of scans that found it
 */
public record Sightings(Instant firstSeen, Instant lastSeen, long lastScanId, int scans) {

    public static Sightings first(long scanId, Instant time) {
        return new Sightings(time, time, scanId, 1);
    }

    /** Joins these sightings with later ones. */
    public Sightings followedBy(Sightings later) {
        return new Sightings(firstSeen, later.lastSeen, later.lastScanId, scans + later.scans);
    }
}
