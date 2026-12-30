package com.leaklens.model;

import java.util.List;

/**
 * The differences between two scans of one project.
 *
 * @param baseline the earlier scan
 * @param current  the later scan
 * @param findings all findings of both scans, each with what happened to it
 */
public record ScanComparison(ScanSummary baseline, ScanSummary current,
        List<ComparedFinding> findings) {

    public ScanComparison {
        findings = List.copyOf(findings);
    }

    public int count(ScanChange change) {
        return (int) findings.stream().filter(finding -> finding.change() == change).count();
    }
}
