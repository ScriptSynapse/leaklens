package com.leaklens.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.RiskFactor;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanStatus;
import com.leaklens.model.ScanSummary;

class ScanComparatorTest {

    @Test
    void ignoresMovedLines() {
        ScanComparison result = compare(List.of(finding(3)), List.of(finding(30)), Set.of());

        assertEquals(1, result.count(ScanChange.UNCHANGED));
        assertEquals(1, result.findings().size());
    }

    @Test
    void countsCopiesOfTheSameSecretInOneFile() {
        ScanComparison more = compare(List.of(finding(1)), List.of(finding(1), finding(2)), Set.of());
        ScanComparison fewer = compare(List.of(finding(1), finding(2)), List.of(finding(1)), Set.of());

        assertEquals(1, more.count(ScanChange.UNCHANGED));
        assertEquals(1, more.count(ScanChange.NEW));
        assertEquals(1, fewer.count(ScanChange.UNCHANGED));
        assertEquals(1, fewer.count(ScanChange.NOT_DETECTED));
    }

    @Test
    void recognisesWhatCameBack() {
        ScanComparison result =
                compare(List.of(), List.of(finding(1)), Set.of(FindingKey.of(finding(9))));

        assertEquals(1, result.count(ScanChange.RECURRING));
    }

    @Test
    void refusesScansOfDifferentProjects() {
        assertThrows(IllegalArgumentException.class, () -> new ScanComparator().compare(
                scan(1, 1), List.of(), scan(2, 2), List.of(), Set.of()));
    }

    private static ScanComparison compare(List<Finding> before, List<Finding> after,
            Set<FindingKey> seenEarlier) {
        return new ScanComparator().compare(scan(1, 1), before, scan(2, 1), after, seenEarlier);
    }

    private static ScanSummary scan(long id, long projectId) {
        return new ScanSummary(id, projectId, "shop", ScanStatus.COMPLETED,
            Instant.EPOCH, Instant.EPOCH, 1, 0, 0, 0,
                Map.of());
    }

    private static Finding finding(int line) {
        return new Finding(CredentialType.API_KEY, "a.yml", line, 80, Finding.MASK,
                new RiskAssessment(List.of(new RiskFactor("Test", 50, 100, "test"))), "fingerprint");
    }
}
