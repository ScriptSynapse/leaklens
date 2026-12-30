package com.leaklens.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The current state of all projects, based on the latest scan of each one. Older scans are left
 * out, because counting the same finding once for every scan would exaggerate the risk.
 *
 * @param projects      number of projects
 * @param filesScanned  files analysed in the latest scans
 * @param totalFindings findings in the latest scans, whatever their status
 * @param resolved      findings the user marked as resolved
 * @param needsAction   findings that are open or under review, by severity
 */
public record Overview(int projects, int filesScanned, int totalFindings, int resolved,
        Map<Severity, Integer> needsAction) {

    public static Overview of(List<ScanSummary> latestScans, List<ScannedFinding> findings) {
        Map<Severity, Integer> needsAction = new EnumMap<>(Severity.class);
        for (Severity severity : Severity.values()) {
            needsAction.put(severity, 0);
        }
        findings.stream()
                .map(ScannedFinding::finding)
                .filter(finding -> finding.getStatus().needsAction())
                .forEach(finding -> needsAction.merge(finding.getSeverity(), 1, Integer::sum));
        int resolved = (int) findings.stream()
                .filter(item -> item.finding().getStatus() == FindingStatus.RESOLVED)
                .count();
        return new Overview(latestScans.size(),
                latestScans.stream().mapToInt(ScanSummary::filesScanned).sum(),
                findings.size(), resolved, Collections.unmodifiableMap(needsAction));
    }

    /** The most serious severity that still needs action, or nothing if all is dealt with. */
    public Optional<Severity> worstOpenSeverity() {
        // The map lists the severities from critical downwards.
        return needsAction.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .map(Map.Entry::getKey)
                .findFirst();
    }

    public int totalNeedingAction() {
        return needsAction.values().stream().mapToInt(Integer::intValue).sum();
    }
}
