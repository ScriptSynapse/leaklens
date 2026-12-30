package com.leaklens.model;

/**
 * A finding together with the scan that reported it.
 *
 * @param scan    scan that reported the finding
 * @param finding the finding itself
 */
public record ScannedFinding(ScanSummary scan, Finding finding) {

    /** Whether one decision covers both: the same secret in the same file of one project. */
    public boolean sharesDecisionWith(ScannedFinding other) {
        return scan.projectId() == other.scan.projectId()
                && FindingKey.of(finding).equals(FindingKey.of(other.finding));
    }
}
