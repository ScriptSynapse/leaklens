package com.leaklens.model;

import java.util.List;

/**
 * How far a credential spread inside one repository, from 0 to 100. The score is always the sum
 * of its factors.
 *
 * @param factors what was counted, and why it gave these points
 */
public record BlastRadius(List<RiskFactor> factors) {

    /** Must be shown wherever the score is. */
    public static final String DISCLAIMER = "This describes how far the credential spread inside "
            + "this repository. It does not show whether anyone outside saw or used it.";

    public BlastRadius {
        factors = List.copyOf(factors);
    }

    public int score() {
        return factors.stream().mapToInt(RiskFactor::points).sum();
    }

    /** Describes the score in one word. */
    public String level() {
        int score = score();
        return score >= 75 ? "Extensive" : score >= 50 ? "Wide" : score >= 25 ? "Moderate"
                : "Limited";
    }
}
