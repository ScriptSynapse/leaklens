package com.leaklens.reports;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.leaklens.model.Finding;
import com.leaklens.model.Project;
import com.leaklens.model.ResolutionStats;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanSummary;

/**
 * Everything a report shows, whatever its format. Findings hold no credential values, so no
 * report can contain one unless the user typed it into a note.
 *
 * @param project      the scanned project
 * @param scan         the scan being reported
 * @param findings     what the scan found, highest risk first
 * @param comparison   changes since the scan before it, if there was one
 * @param includeNotes whether the user chose to include their own notes
 * @param createdAt    when the report was created
 */
public record ReportData(Project project, ScanSummary scan, List<Finding> findings,
        Optional<ScanComparison> comparison, boolean includeNotes, Instant createdAt) {

    static final String DISCLAIMER = "Scores are estimates. LEAKLENS does not test whether a "
            + "credential works, and it cannot promise that every exposed credential was found.";

    public ReportData {
        findings = List.copyOf(findings);
    }

    ResolutionStats resolution() {
        return ResolutionStats.of(findings);
    }

    String resolvedText() {
        return resolution().resolvedPercentage().isPresent()
                ? resolution().resolvedPercentage().getAsInt() + "%" : "Nothing to resolve";
    }
}
