package com.leaklens.model;

import java.util.Objects;

/**
 * One potential credential exposure.
 *
 * <p>There is deliberately no field for the detected value. Only its keyed fingerprint is
 * kept, so a finding can be stored, displayed or exported without exposing the credential.
 *
 * <p>What was found never changes, so those fields are final. How the user handles it does
 * change, but only through methods that validate the new value.
 */
public class Finding {

    private final CredentialType type;
    private final String relativePath;
    private final int lineNumber;
    private final int riskScore;
    private final String fingerprint;

    private FindingStatus status = FindingStatus.OPEN;
    private String remediationNote = "";

    public Finding(CredentialType type, String relativePath, int lineNumber, int riskScore,
            String fingerprint) {
        this.type = Objects.requireNonNull(type, "type");
        this.relativePath = requireText(relativePath, "relativePath");
        this.fingerprint = requireText(fingerprint, "fingerprint");
        if (lineNumber < 1) {
            throw new IllegalArgumentException("Line numbers start at 1, but was " + lineNumber);
        }
        Severity.fromScore(riskScore); // Rejects scores outside 0 to 100.
        this.lineNumber = lineNumber;
        this.riskScore = riskScore;
    }

    public CredentialType getType() {
        return type;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public int getRiskScore() {
        return riskScore;
    }

    /** Derived from the score, so the two can never disagree. */
    public Severity getSeverity() {
        return Severity.fromScore(riskScore);
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public FindingStatus getStatus() {
        return status;
    }

    public void setStatus(FindingStatus status) {
        this.status = Objects.requireNonNull(status, "status");
    }

    public String getRemediationNote() {
        return remediationNote;
    }

    public void setRemediationNote(String remediationNote) {
        this.remediationNote = Objects.requireNonNull(remediationNote, "remediationNote").strip();
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
