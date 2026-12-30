package com.leaklens.reports;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.remediation.RemediationAdvisor;
import com.leaklens.util.Formats;

/**
 * Writes a report for spreadsheet programs: a summary, an empty line, then one row for each
 * finding.
 */
class CsvReportWriter implements ReportWriter {

    private final RemediationAdvisor advisor = new RemediationAdvisor();

    @Override
    public void write(ReportData report, OutputStream output) throws IOException {
        Writer writer = CsvRows.open(output);
        writeSummary(writer, report);
        CsvRows.write(writer, List.of());
        writeFindings(writer, report);
        writer.flush();
    }

    private static void writeSummary(Writer writer, ReportData report) throws IOException {
        ScanSummary scan = report.scan();
        CsvRows.write(writer, List.of("LEAKLENS security report"));
        CsvRows.write(writer, List.of("Project", report.project().name()));
        CsvRows.write(writer, List.of("Folder", report.project().rootDirectory()));
        CsvRows.write(writer, List.of("Scan ID", scan.id()));
        CsvRows.write(writer, List.of("Scan date", Formats.dateTime(scan.finishedAt())));
        CsvRows.write(writer, List.of("Report created", Formats.dateTime(report.createdAt())));
        CsvRows.write(writer, List.of("Files scanned", scan.filesScanned()));
        CsvRows.write(writer, List.of("Files and folders skipped", scan.filesSkipped()));
        CsvRows.write(writer, List.of("Total findings", scan.totalFindings()));
        for (Severity severity : Severity.values()) {
            CsvRows.write(writer, List.of(severity.displayName() + " findings",
                    scan.findingsBySeverity().get(severity)));
        }
        for (FindingStatus status : FindingStatus.values()) {
            CsvRows.write(writer, List.of("Status: " + status.displayName(),
                    report.resolution().count(status)));
        }
        CsvRows.write(writer, List.of("Share resolved", report.resolvedText()));
        if (report.comparison().isPresent()) {
            ScanComparison comparison = report.comparison().get();
            CsvRows.write(writer, List.of("Compared with scan from",
                    Formats.dateTime(comparison.baseline().finishedAt())));
            for (ScanChange change : ScanChange.values()) {
                CsvRows.write(writer, List.of("Change: " + change.displayName(), comparison.count(change)));
            }
        }
        CsvRows.write(writer, List.of("Note", ReportData.DISCLAIMER));
    }

    private void writeFindings(Writer writer, ReportData report) throws IOException {
        List<Object> titles = new ArrayList<>(List.of("ID", "Severity", "Risk score",
                "Confidence (%)", "Type", "Value (masked)", "File", "Line", "Status",
                "Score explanation", "Recommended steps"));
        if (report.includeNotes()) {
            titles.add("User's note");
        }
        CsvRows.write(writer, titles);
        for (Finding finding : report.findings()) {
            List<Object> row = new ArrayList<>(List.of(
                    FindingKey.of(finding).reference(), finding.getSeverity().displayName(),
                    finding.getRiskScore(), finding.getConfidence(),
                    finding.getType().displayName(), finding.getMaskedPreview(),
                    finding.getRelativePath(), finding.getLineNumber(),
                    finding.getStatus().displayName(),
                    finding.getRisk().factors().stream()
                            .map(factor -> factor.name() + " " + factor.points() + "/"
                                    + factor.maximum() + " (" + factor.explanation() + ")")
                            .collect(Collectors.joining("; ")),
                    String.join(" ", advisor.stepsFor(finding.getType()))));
            if (report.includeNotes()) {
                row.add(finding.getRemediationNote());
            }
            CsvRows.write(writer, row);
        }
    }
}
