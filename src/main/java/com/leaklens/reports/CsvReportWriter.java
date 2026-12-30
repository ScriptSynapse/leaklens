package com.leaklens.reports;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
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

    /** Tells Excel that the file is UTF-8. Without it, names such as "résumé" are garbled. */
    private static final char BYTE_ORDER_MARK = '\uFEFF';

    private final RemediationAdvisor advisor = new RemediationAdvisor();

    @Override
    public void write(ReportData report, OutputStream output) throws IOException {
        Writer writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
        writer.write(BYTE_ORDER_MARK);
        writeSummary(writer, report);
        writeRow(writer, List.of());
        writeFindings(writer, report);
        writer.flush();
    }

    private static void writeSummary(Writer writer, ReportData report) throws IOException {
        ScanSummary scan = report.scan();
        writeRow(writer, List.of("LEAKLENS security report"));
        writeRow(writer, List.of("Project", report.project().name()));
        writeRow(writer, List.of("Folder", report.project().rootDirectory()));
        writeRow(writer, List.of("Scan ID", scan.id()));
        writeRow(writer, List.of("Scan date", Formats.dateTime(scan.finishedAt())));
        writeRow(writer, List.of("Report created", Formats.dateTime(report.createdAt())));
        writeRow(writer, List.of("Files scanned", scan.filesScanned()));
        writeRow(writer, List.of("Files and folders skipped", scan.filesSkipped()));
        writeRow(writer, List.of("Total findings", scan.totalFindings()));
        for (Severity severity : Severity.values()) {
            writeRow(writer, List.of(severity.displayName() + " findings",
                    scan.findingsBySeverity().get(severity)));
        }
        for (FindingStatus status : FindingStatus.values()) {
            writeRow(writer, List.of("Status: " + status.displayName(),
                    report.resolution().count(status)));
        }
        writeRow(writer, List.of("Share resolved", report.resolvedText()));
        if (report.comparison().isPresent()) {
            ScanComparison comparison = report.comparison().get();
            writeRow(writer, List.of("Compared with scan from",
                    Formats.dateTime(comparison.baseline().finishedAt())));
            for (ScanChange change : ScanChange.values()) {
                writeRow(writer, List.of("Change: " + change.displayName(), comparison.count(change)));
            }
        }
        writeRow(writer, List.of("Note", ReportData.DISCLAIMER));
    }

    private void writeFindings(Writer writer, ReportData report) throws IOException {
        List<Object> titles = new ArrayList<>(List.of("ID", "Severity", "Risk score",
                "Confidence (%)", "Type", "Value (masked)", "File", "Line", "Status",
                "Score explanation", "Recommended steps"));
        if (report.includeNotes()) {
            titles.add("User's note");
        }
        writeRow(writer, titles);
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
            writeRow(writer, row);
        }
    }

    private static void writeRow(Writer writer, List<?> values) throws IOException {
        writer.write(values.stream().map(CsvReportWriter::cell).collect(Collectors.joining(",")));
        writer.write("\r\n"); // The line ending that the CSV standard (RFC 4180) asks for.
    }

    /**
     * Turns a value into a safe cell. Spreadsheets run text that starts with a character such as
     * "=" as a formula, and an attacker can choose the file names in a project. A leading
     * apostrophe makes the spreadsheet treat the text as text.
     */
    private static String cell(Object value) {
        String text = String.valueOf(value);
        if (!(value instanceof Number) && !text.isEmpty() && "=+-@\t\r\n".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
