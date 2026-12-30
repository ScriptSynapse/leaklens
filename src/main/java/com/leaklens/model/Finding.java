package com.leaklens.model;

import java.util.Objects;

/**
 * One potential credential exposure.
 *
 * <p>There is deliberately no field for the detected value. Only its keyed fingerprint and a
 * masked preview are kept, so a finding can be stored, displayed or exported without exposing
 * the credential.
 *
 * <p>What was found never changes, so those fields are final. How the user handles it does
 * change, but only through methods that validate the new value.
 */
public class Finding {

    /** Stands for the hidden part of every credential, however long that part is. */
    public static final String MASK = "\u2022".repeat(8);

    private final CredentialType type;
    private final String relativePath;
    private final int lineNumber;
    private final int confidence;
    private final String maskedPreview;
    private final RiskAssessment risk;
    private final String fingerprint;
    private final FindingPlace place;

    private FindingStatus status = FindingStatus.OPEN;
    private String remediationNote = "";

    /**
     * @param confidence    how sure the detection is, from 0 to 100
     * @param maskedPreview text that ends with {@link #MASK}, or empty if none was kept
     */
    public Finding(CredentialType type, String relativePath, int lineNumber, int confidence,
            String maskedPreview, RiskAssessment risk, String fingerprint) {
        this(type, relativePath, lineNumber, confidence, maskedPreview, risk, fingerprint,
                FindingPlace.UNKNOWN);
    }

    /** Creates a finding of a scan that has just run, which knows its rule and exact place. */
    public Finding(CredentialType type, String relativePath, int lineNumber, int confidence,
            String maskedPreview, RiskAssessment risk, String fingerprint, FindingPlace place) {
        this.place = Objects.requireNonNull(place, "place");
        this.type = Objects.requireNonNull(type, "type");
        this.relativePath = requireText(relativePath, "relativePath");
        this.risk = Objects.requireNonNull(risk, "risk");
        this.fingerprint = requireText(fingerprint, "fingerprint");
        if (lineNumber < 1) {
            throw new IllegalArgumentException("Line numbers start at 1, but was " + lineNumber);
        }
        if (confidence < 0 || confidence > 100) {
            throw new IllegalArgumentException("Confidence is from 0 to 100, but was " + confidence);
        }
        if (!maskedPreview.isEmpty() && !maskedPreview.endsWith(MASK)) {
            // The text itself is left out, because it could be a credential.
            throw new IllegalArgumentException("The preview is not masked");
        }
        this.lineNumber = lineNumber;
        this.confidence = confidence;
        this.maskedPreview = maskedPreview;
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

    /** How sure the detection is, from 0 to 100. */
    public int getConfidence() {
        return confidence;
    }

    /** Shows what kind of value was found, or is empty if version 1 saved the finding. */
    public String getMaskedPreview() {
        return maskedPreview;
    }

    /** The score together with the factors that explain it. */
    public RiskAssessment getRisk() {
        return risk;
    }

    public int getRiskScore() {
        return risk.score();
    }

    public Severity getSeverity() {
        return risk.severity();
    }

    public String getFingerprint() {
        return fingerprint;
    }

    /** The rule and exact place, which are not kept in the scan history. */
    public FindingPlace getPlace() {
        return place;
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
