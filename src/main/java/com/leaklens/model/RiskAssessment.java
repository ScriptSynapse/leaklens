package com.leaklens.model;

import java.util.List;

/**
 * An explained risk score. The score is always the sum of its factors, so the explanation
 * shown to the user cannot disagree with the number.
 *
 * <p>It is an estimate. It does not show that a credential works or can be exploited.
 */
public record RiskAssessment(List<RiskFactor> factors) {

    public RiskAssessment {
        factors = List.copyOf(factors);
        Severity.fromScore(sum(factors)); // Rejects totals outside 0 to 100.
    }

    public int score() {
        return sum(factors);
    }

    public Severity severity() {
        return Severity.fromScore(score());
    }

    private static int sum(List<RiskFactor> factors) {
        return factors.stream().mapToInt(RiskFactor::points).sum();
    }
}
