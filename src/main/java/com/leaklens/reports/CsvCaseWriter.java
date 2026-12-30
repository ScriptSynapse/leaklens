package com.leaklens.reports;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.util.List;
import java.util.Map;

import com.leaklens.model.CaseEvent;
import com.leaklens.model.CodeLocation;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.RefExposure;
import com.leaklens.model.RiskFactor;
import com.leaklens.util.Formats;

/** Writes a case for spreadsheet programs, as several tables with an empty line between them. */
class CsvCaseWriter implements CaseReportWriter {

    @Override
    public void write(CaseReportData report, OutputStream output) throws IOException {
        Writer writer = CsvRows.open(output);
        CsvRows.write(writer, List.of("LEAKLENS exposure case"));
        for (Map.Entry<String, String> fact : report.facts().entrySet()) {
            CsvRows.write(writer, List.of(fact.getKey(), fact.getValue()));
        }
        CsvRows.write(writer, List.of("Note", CaseReportData.DISCLAIMER));

        start(writer, "Case history", "When", "Step", "Source", "Detail");
        for (CaseEvent event : report.file().exposureCase().events()) {
            CsvRows.write(writer, List.of(Formats.dateTime(event.createdAt()),
                    event.kind().displayName(), event.byUser() ? "User" : "LEAKLENS",
                    report.detail(event)));
        }
        if (report.file().radius().isPresent()) {
            start(writer, "Blast radius", "Factor", "Points", "Maximum", "Explanation");
            for (RiskFactor factor : report.file().radius().get().factors()) {
                CsvRows.write(writer, List.of(factor.name(), factor.points(), factor.maximum(),
                        factor.explanation()));
            }
        }
        start(writer, "Timeline", "Commit", "Commit date", "Event", "File", "Line", "Moved from",
                "Found by", "File version", "Author");
        for (ExposureEvent event : report.events()) {
            CsvRows.write(writer, List.of(event.commit().hash(), CaseReportData.describeTime(event),
                    event.kind().displayName(), event.relativePath(),
                    event.lineNumber() == 0 ? "" : event.lineNumber(), event.previousPath(),
                    event.lineNumber() == 0 ? "" : event.byValue() ? "Value" : "Detection",
                    event.blob(), report.describeAuthor(event)));
        }
        if (report.file().stillFound() && report.file().timeline().isPresent()) {
            ExposureTimeline timeline = report.file().timeline().get();
            start(writer, "Current files", "File", "Line");
            for (CodeLocation location : timeline.current()) {
                CsvRows.write(writer, List.of(location.relativePath(), location.lineNumber()));
            }
            start(writer, "Branches and tags", "Name", "Kind", "Commit", "Newest commit has it");
            for (RefExposure ref : timeline.refs()) {
                CsvRows.write(writer, List.of(ref.ref().name(), ref.ref().kind().displayName(),
                        ref.ref().commit(), ref.atTip() ? "Yes" : "No"));
            }
        }
        writer.flush();
    }

    private static void start(Writer writer, String title, Object... columns) throws IOException {
        CsvRows.write(writer, List.of());
        CsvRows.write(writer, List.of(title));
        CsvRows.write(writer, List.of(columns));
    }
}
