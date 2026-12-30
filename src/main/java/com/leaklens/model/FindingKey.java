package com.leaklens.model;

/**
 * Identifies the same secret in the same file across scans.
 *
 * <p>The line number is left out on purpose. Adding a line at the top of a file moves everything
 * below it, but does not create new exposures.
 */
public record FindingKey(String fingerprint, String relativePath) {

    public static FindingKey of(Finding finding) {
        return new FindingKey(finding.getFingerprint(), finding.getRelativePath());
    }
}
