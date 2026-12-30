package com.leaklens.model;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalInt;

/** Shows how far the user has come in dealing with a group of findings. */
public record ResolutionStats(Map<FindingStatus, Integer> counts) {

    public static ResolutionStats of(Collection<Finding> findings) {
        Map<FindingStatus, Integer> counts = new EnumMap<>(FindingStatus.class);
        for (FindingStatus status : FindingStatus.values()) {
            counts.put(status, 0);
        }
        findings.forEach(finding -> counts.merge(finding.getStatus(), 1, Integer::sum));
        return new ResolutionStats(Collections.unmodifiableMap(counts));
    }

    public int count(FindingStatus status) {
        return counts.get(status);
    }

    /**
     * Returns the percentage of real findings that are resolved, or nothing if there are none.
     * False positives never needed fixing, so they do not count. The result is rounded down, so
     * 100% always means that everything is resolved.
     */
    public OptionalInt resolvedPercentage() {
        int real = counts.values().stream().mapToInt(Integer::intValue).sum()
                - count(FindingStatus.FALSE_POSITIVE);
        return real == 0 ? OptionalInt.empty()
                : OptionalInt.of((int) (100L * count(FindingStatus.RESOLVED) / real));
    }
}
