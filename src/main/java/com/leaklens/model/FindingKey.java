package com.leaklens.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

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

    /**
     * A short name for people, such as "3A9C21F0". It stays the same in every scan and report.
     * Two different findings could share one by chance, so the program itself never relies on it.
     */
    public String reference() {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    (fingerprint + "\n" + relativePath).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(hash, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256", e);
        }
    }
}
