package com.leaklens.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.leaklens.model.CredentialType;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.RiskFactor;
import com.leaklens.model.Severity;

class RiskCalculatorTest {

    private final RiskCalculator calculator = new RiskCalculator();

    @Test
    void theWorstCaseScoresExactlyOneHundred() {
        RiskAssessment risk = calculator.assess(CredentialType.PRIVATE_KEY,
                new ContextAssessment(100, List.of("a"), FileContext.PRODUCTION, true, true, true),
                new ExposureContext(2, true));

        assertEquals(List.of(30, 25, 20, 15, 10), points(risk));
        assertEquals(100, risk.score());
        assertEquals(List.of(30, 25, 20, 15, 10),
                risk.factors().stream().map(RiskFactor::maximum).toList());
    }

    @Test
    void anUnidentifiedRandomStringStaysLow() {
        RiskAssessment risk = calculator.assess(CredentialType.HIGH_ENTROPY_STRING,
                new ContextAssessment(30, List.of("a"), FileContext.SOURCE_CODE, false, true, false),
                new ExposureContext(1, true));

        assertEquals(List.of(5, 8, 14, 10, 0), points(risk));
        assertEquals(Severity.LOW, risk.severity());
    }

    private static List<Integer> points(RiskAssessment risk) {
        return risk.factors().stream().map(RiskFactor::points).toList();
    }
}
