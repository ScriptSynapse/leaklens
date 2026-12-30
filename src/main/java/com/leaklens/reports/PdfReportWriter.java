package com.leaklens.reports;

import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.RiskFactor;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.Severity;
import com.leaklens.remediation.RemediationAdvisor;
import com.leaklens.util.Formats;

/** Writes a report for reading and printing. */
class PdfReportWriter implements ReportWriter {

    private static final float INDENT = 16;
    /** The colours of the application, so that both look the same. */
    private static final Map<Severity, Color> COLOURS = new EnumMap<>(Map.of(
            Severity.CRITICAL, new Color(0xc8435a),
            Severity.HIGH, new Color(0xde8238),
            Severity.MEDIUM, new Color(0xe0bd45),
            Severity.LOW, new Color(0x3a8ddb),
            Severity.INFORMATIONAL, new Color(0xa3a9b3)));

    private final RemediationAdvisor advisor = new RemediationAdvisor();

    @Override
    public void write(ReportData report, OutputStream output) throws IOException {
        try (PdfCanvas canvas = new PdfCanvas()) {
            writeSummary(canvas, report);
            writeRecommendations(canvas, report.findings());
            writeFindings(canvas, report);
            canvas.save("LEAKLENS security report: " + report.project().name(), output);
        }
    }

    private static void writeSummary(PdfCanvas canvas, ReportData report) throws IOException {
        ScanSummary scan = report.scan();
        canvas.title("Security report: " + report.project().name());
        canvas.muted("Created by LEAKLENS on " + Formats.dateTime(report.createdAt())
                + ". Detected values are never included.", 0);

        canvas.heading("Scan");
        canvas.field("Project", report.project().name());
        canvas.field("Folder", report.project().rootDirectory().toString());
        canvas.field("Scan ID", String.valueOf(scan.id()));
        canvas.field("Scan date", Formats.dateTime(scan.finishedAt()));
        canvas.field("Files scanned", Formats.number(scan.filesScanned()));
        canvas.field("Files and folders skipped", Formats.number(scan.filesSkipped()));
        canvas.field("Total findings", Formats.number(scan.totalFindings()));

        canvas.heading("Findings by severity");
        int largest = Collections.max(scan.findingsBySeverity().values());
        for (Map.Entry<Severity, Integer> entry : scan.findingsBySeverity().entrySet()) {
            canvas.bar(entry.getKey().displayName(), entry.getValue(), largest,
                    COLOURS.get(entry.getKey()));
        }

        canvas.heading("Resolution");
        for (FindingStatus status : FindingStatus.values()) {
            canvas.field(status.displayName(), Formats.number(report.resolution().count(status)));
        }
        canvas.field("Share resolved", report.resolvedText());
        canvas.muted("False positives are left out of the percentage.", 0);

        if (report.comparison().isPresent()) {
            ScanComparison comparison = report.comparison().get();
            canvas.heading("Changes since " + Formats.dateTime(comparison.baseline().finishedAt()));
            for (ScanChange change : ScanChange.values()) {
                canvas.field(change.displayName(), Formats.number(comparison.count(change)));
            }
        }
        canvas.gap(10);
        canvas.muted(ReportData.DISCLAIMER, 0);
    }

    /** Lists the steps once for each type, because they are the same for all its findings. */
    private void writeRecommendations(PdfCanvas canvas, List<Finding> findings) throws IOException {
        if (findings.isEmpty()) {
            return;
        }
        canvas.heading("Recommended steps");
        List<CredentialType> types =
                findings.stream().map(Finding::getType).distinct().sorted().toList();
        for (CredentialType type : types) {
            canvas.gap(4);
            canvas.strong(type.displayName(), 0);
            int number = 1;
            for (String step : advisor.stepsFor(type)) {
                canvas.text(number++ + ". " + step, INDENT);
            }
        }
    }

    private static void writeFindings(PdfCanvas canvas, ReportData report) throws IOException {
        canvas.heading("Findings");
        if (report.findings().isEmpty()) {
            // Why something was skipped is not saved, so the sentence only covers the rest.
            canvas.text("No potential credentials were found in the files that were scanned.", 0);
        }
        for (Finding finding : report.findings()) {
            canvas.gap(6);
            canvas.marker(COLOURS.get(finding.getSeverity()));
            canvas.strong(finding.getSeverity().displayName() + " " + finding.getRiskScore() + ": "
                    + finding.getType().displayName(), INDENT);
            canvas.text(finding.getRelativePath() + ", line " + finding.getLineNumber(), INDENT);
            canvas.text("Status: " + finding.getStatus().displayName() + ". Confidence: "
                    + finding.getConfidence() + "%. ID: " + FindingKey.of(finding).reference(),
                    INDENT);
            if (!finding.getMaskedPreview().isEmpty()) {
                canvas.text("Value: " + finding.getMaskedPreview(), INDENT);
            }
            canvas.muted(finding.getRisk().factors().stream()
                    .map(PdfReportWriter::describe).collect(Collectors.joining(". ")), INDENT);
            if (report.includeNotes() && !finding.getRemediationNote().isEmpty()) {
                canvas.text("Note: " + finding.getRemediationNote(), INDENT);
            }
        }
    }

    private static String describe(RiskFactor factor) {
        return factor.name() + " " + factor.points() + "/" + factor.maximum() + ": "
                + factor.explanation();
    }
}
