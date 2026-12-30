package com.leaklens.project;

import java.util.Collections;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

import com.leaklens.model.Coverage;
import com.leaklens.model.Finding;
import com.leaklens.model.Severity;

/**
 * What a check of a project found.
 *
 * @param findings potential credentials, highest risk first
 * @param coverage what was examined, without which "no findings" says nothing
 * @param rules    what each rule looks for, by its identifier
 */
public record CheckReport(List<Finding> findings, Coverage coverage,
        SortedMap<String, String> rules) {

    public CheckReport {
        findings = List.copyOf(findings);
        rules = Collections.unmodifiableSortedMap(new TreeMap<>(rules));
    }

    /** Returns the findings that are at least this severe. */
    public List<Finding> findingsFrom(Severity threshold) {
        return findings.stream()
                .filter(finding -> finding.getSeverity().compareTo(threshold) <= 0).toList();
    }

    /** Whether everything was examined and nothing was found. An incomplete check is never clean. */
    public boolean isClean() {
        return coverage.isComplete() && findings.isEmpty();
    }
}
