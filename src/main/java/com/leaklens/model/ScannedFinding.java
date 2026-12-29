package com.leaklens.model;

import java.util.Objects;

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
                && Objects.equals(finding.getFingerprint(), other.finding.getFingerprint())
                && Objects.equals(finding.getRelativePath(), other.finding.getRelativePath());
    }
}
