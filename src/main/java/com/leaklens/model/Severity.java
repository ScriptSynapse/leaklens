package com.leaklens.model;

/** Severity bands for risk scores from 0 to 100, listed from most to least severe. */
public enum Severity {

    CRITICAL("Critical", 80),
    HIGH("High", 60),
    MEDIUM("Medium", 40),
    LOW("Low", 20),
    INFORMATIONAL("Informational", 0);

    private static final int MAXIMUM_SCORE = 100;

    private final String displayName;
    private final int minimumScore;

    Severity(String displayName, int minimumScore) {
        this.displayName = displayName;
        this.minimumScore = minimumScore;
    }

    /**
     * Returns the band that contains the score.
     *
     * @throws IllegalArgumentException if the score is outside 0 to 100
     */
    public static Severity fromScore(int score) {
        if (score < 0 || score > MAXIMUM_SCORE) {
            throw new IllegalArgumentException("Risk score must be from 0 to 100, but was " + score);
        }
        // Bands are declared from highest to lowest, so the first match is the right one.
        for (Severity severity : values()) {
            if (score >= severity.minimumScore) {
                return severity;
            }
        }
        throw new IllegalStateException("No severity band covers score " + score);
    }

    public String displayName() {
        return displayName;
    }

    public int minimumScore() {
        return minimumScore;
    }
}
