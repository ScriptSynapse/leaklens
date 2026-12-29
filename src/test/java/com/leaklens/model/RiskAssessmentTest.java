package com.leaklens.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

class RiskAssessmentTest {

    @Test
    void scoreIsTheSumOfItsFactors() {
        RiskAssessment risk = new RiskAssessment(List.of(
                new RiskFactor("A", 30, 30, "a"), new RiskFactor("B", 32, 70, "b")));

        assertEquals(62, risk.score());
        assertEquals(Severity.HIGH, risk.severity());
    }

    @Test
    void rejectsPointsAboveTheMaximum() {
        assertThrows(IllegalArgumentException.class, () -> new RiskFactor("A", 31, 30, "a"));
        assertThrows(IllegalArgumentException.class, () -> new RiskAssessment(List.of(
                new RiskFactor("A", 60, 60, "a"), new RiskFactor("B", 60, 60, "b"))));
    }
}
