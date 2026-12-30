package com.leaklens.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class OverviewTest {

    private static final ScanSummary SCAN = new ScanSummary(1, 1, "shop", ScanStatus.COMPLETED,
            Instant.EPOCH, Instant.EPOCH,
            10, 0, 0, 0, Map.of());

    @Test
    void separatesFindingsThatStillNeedAction() {
        Overview overview = Overview.of(List.of(SCAN, SCAN), List.of(
                finding(90, FindingStatus.OPEN), finding(85, FindingStatus.UNDER_REVIEW),
                finding(95, FindingStatus.RESOLVED), finding(70, FindingStatus.FALSE_POSITIVE)));

        assertEquals(2, overview.projects());
        assertEquals(20, overview.filesScanned());
        assertEquals(4, overview.totalFindings());
        assertEquals(1, overview.resolved());
        assertEquals(2, overview.totalNeedingAction());
        assertEquals(2, overview.needsAction().get(Severity.CRITICAL));
        assertEquals(0, overview.needsAction().get(Severity.HIGH));
        assertEquals(Severity.CRITICAL, overview.worstOpenSeverity().orElseThrow());
        assertTrue(Overview.of(List.of(SCAN), List.of()).worstOpenSeverity().isEmpty());
    }

    private static ScannedFinding finding(int score, FindingStatus status) {
        Finding finding = new Finding(CredentialType.API_KEY, "a.yml", 1, 80, Finding.MASK,
                new RiskAssessment(List.of(new RiskFactor("Test", score, 100, "test"))), "fingerprint");
        finding.setStatus(status);
        return new ScannedFinding(SCAN, finding);
    }
}
