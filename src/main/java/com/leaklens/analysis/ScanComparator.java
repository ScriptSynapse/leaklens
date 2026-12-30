package com.leaklens.analysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.leaklens.model.ComparedFinding;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;

/** Works out what changed between two scans of the same project. */
public class ScanComparator {

    /**
     * Compares two scans. Findings match if they have the same secret in the same file.
     *
     * @param seenEarlier what scans before the baseline found, to recognise what came back
     */
    public ScanComparison compare(ScanSummary baseline, List<Finding> baselineFindings,
            ScanSummary current, List<Finding> currentFindings, Set<FindingKey> seenEarlier) {
        if (baseline.projectId() != current.projectId()) {
            throw new IllegalArgumentException("Only scans of the same project can be compared");
        }
        // A file can contain one secret several times, so each key has a queue of findings and
        // every match uses up one of them.
        Map<FindingKey, Deque<Finding>> unmatched = new HashMap<>();
        for (Finding finding : baselineFindings) {
            unmatched.computeIfAbsent(FindingKey.of(finding), key -> new ArrayDeque<>()).add(finding);
        }
        List<ComparedFinding> results = new ArrayList<>();
        for (Finding finding : currentFindings) {
            FindingKey key = FindingKey.of(finding);
            Deque<Finding> matches = unmatched.get(key);
            ScanChange change;
            if (matches != null && !matches.isEmpty()) {
                matches.remove();
                change = ScanChange.UNCHANGED;
            } else if (matches == null && seenEarlier.contains(key)) {
                change = ScanChange.RECURRING;
            } else {
                change = ScanChange.NEW;
            }
            results.add(new ComparedFinding(change, new ScannedFinding(current, finding)));
        }
        unmatched.values().forEach(left -> left.forEach(finding -> results.add(
                new ComparedFinding(ScanChange.NOT_DETECTED, new ScannedFinding(baseline, finding)))));
        results.sort(Comparator.comparing(ComparedFinding::change)
                .thenComparing(result -> -result.item().finding().getRiskScore())
                .thenComparing(result -> result.item().finding().getRelativePath())
                .thenComparing(result -> result.item().finding().getLineNumber()));
        return new ScanComparison(baseline, current, results);
    }
}
