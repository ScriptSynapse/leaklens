package com.leaklens.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;

class ResolutionStatsTest {

    @Test
    void leavesFalsePositivesOutOfThePercentage() {
        assertEquals(OptionalInt.of(66), percentage(FindingStatus.RESOLVED, FindingStatus.RESOLVED,
                FindingStatus.OPEN, FindingStatus.FALSE_POSITIVE));
        assertEquals(OptionalInt.empty(), percentage(FindingStatus.FALSE_POSITIVE));
        assertEquals(OptionalInt.empty(), percentage());
    }

    private static OptionalInt percentage(FindingStatus... statuses) {
        return ResolutionStats.of(Arrays.stream(statuses).map(status -> {
            Finding finding = new Finding(CredentialType.API_KEY, "a.yml", 1, 80, Finding.MASK,
                    new RiskAssessment(List.of(new RiskFactor("Test", 50, 100, "test"))), "f");
            finding.setStatus(status);
            return finding;
        }).toList()).resolvedPercentage();
    }
}
