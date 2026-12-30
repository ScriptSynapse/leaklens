package com.leaklens.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * An entry in the scan history. Its findings are loaded separately when they are needed.
 *
 * @param id                 database key
 * @param projectId          database key of the scanned project
 * @param projectName        name of the scanned project
 * @param status             how the scan ended. Only a completed scan can have findings
 * @param startedAt          when the scan began
 * @param finishedAt         when the scan ended
 * @param filesScanned       number of files analysed
 * @param filesSkipped       number of files and folders left out
 * @param bytesScanned       total size of the analysed files
 * @param ignoredCandidates  matches dismissed as harmless
 * @param findingsBySeverity number of findings in every severity band
 */
public record ScanSummary(long id, long projectId, String projectName, ScanStatus status,
        Instant startedAt, Instant finishedAt, int filesScanned, int filesSkipped, long bytesScanned,
        int ignoredCandidates, Map<Severity, Integer> findingsBySeverity) {

    public ScanSummary {
        // Unlike Map.copyOf, an EnumMap keeps the bands in order, from critical downwards.
        Map<Severity, Integer> ordered = new EnumMap<>(Severity.class);
        ordered.putAll(findingsBySeverity);
        findingsBySeverity = Collections.unmodifiableMap(ordered);
    }

    public int totalFindings() {
        return findingsBySeverity.values().stream().mapToInt(Integer::intValue).sum();
    }

    public Duration duration() {
        return Duration.between(startedAt, finishedAt);
    }
}
