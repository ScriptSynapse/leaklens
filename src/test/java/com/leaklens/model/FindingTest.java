package com.leaklens.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

class FindingTest {

    @Test
    void startsOpenWithSeverityTakenFromItsScore() {
        Finding finding = finding(12, 85);

        assertEquals(FindingStatus.OPEN, finding.getStatus());
        assertEquals(Severity.CRITICAL, finding.getSeverity());
    }

    @Test
    void recordsHowTheUserHandledIt() {
        Finding finding = finding(12, 85);

        finding.setStatus(FindingStatus.RESOLVED);
        finding.setRemediationNote("  Key rotated  ");

        assertEquals(FindingStatus.RESOLVED, finding.getStatus());
        assertEquals("Key rotated", finding.getRemediationNote());
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> finding(0, 50));
        assertThrows(IllegalArgumentException.class, () -> finding(1, 101));
        assertThrows(IllegalArgumentException.class,
                () -> new Finding(CredentialType.API_KEY, "App.java", 1, risk(50), " "));
        assertThrows(NullPointerException.class, () -> finding(1, 50).setStatus(null));
    }

    private static Finding finding(int lineNumber, int riskScore) {
        return new Finding(CredentialType.API_KEY, "src/App.java", lineNumber,
                risk(riskScore), "test-fingerprint");
    }

    private static RiskAssessment risk(int score) {
        return new RiskAssessment(List.of(new RiskFactor("Test factor", score, 100, "test")));
    }
}
