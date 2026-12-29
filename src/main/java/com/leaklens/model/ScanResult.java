package com.leaklens.model;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Outcome of one scan.
 *
 * @param project           project that was scanned
 * @param startedAt         when the scan began
 * @param finishedAt        when the scan ended
 * @param discovery         files scanned, and everything that was skipped
 * @param findings          potential exposures, highest risk first
 * @param ignoredCandidates matches dismissed as placeholders, references or ordinary text
 */
public record ScanResult(Project project, Instant startedAt, Instant finishedAt,
        DiscoveryResult discovery, List<Finding> findings, int ignoredCandidates) {

    public ScanResult {
        findings = List.copyOf(findings);
    }

    /** Number of findings in every severity band, including bands with none. */
    public Map<Severity, Integer> countBySeverity() {
        Map<Severity, Integer> counts = new EnumMap<>(Severity.class);
        for (Severity severity : Severity.values()) {
            counts.put(severity, 0);
        }
        findings.forEach(finding -> counts.merge(finding.getSeverity(), 1, Integer::sum));
        return counts;
    }
}
