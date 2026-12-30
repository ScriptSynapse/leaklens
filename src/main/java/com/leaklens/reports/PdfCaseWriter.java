package com.leaklens.reports;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;

import com.leaklens.model.BlastRadius;
import com.leaklens.model.CaseEvent;
import com.leaklens.model.CodeLocation;
import com.leaklens.model.ExposureEvent;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.RefExposure;
import com.leaklens.model.RiskFactor;
import com.leaklens.util.Formats;

/** Writes a case for reading and printing. */
class PdfCaseWriter implements CaseReportWriter {

    private static final float INDENT = 16;
    /** A longer list is hard to read on paper. The CSV file always has everything. */
    private static final int MAXIMUM_ROWS = 200;

    @Override
    public void write(CaseReportData report, OutputStream output) throws IOException {
        try (PdfCanvas canvas = new PdfCanvas()) {
            String number = report.file().exposureCase().number();
            canvas.title("Exposure case " + number);
            canvas.muted(CaseReportData.DISCLAIMER, 0);
            canvas.heading("Summary");
            for (Map.Entry<String, String> fact : report.facts().entrySet()) {
                canvas.field(fact.getKey(), fact.getValue());
            }
            writeSteps(canvas, report);
            if (report.file().radius().isPresent()) {
                writeRadius(canvas, report.file().radius().get());
            }
            writeEvents(canvas, report);
            if (report.file().stillFound() && report.file().timeline().isPresent()) {
                writePlaces(canvas, report.file().timeline().get());
            }
            canvas.save("LEAKLENS exposure case " + number + ": "
                    + report.file().exposureCase().projectName(), output);
        }
    }

    private static void writeSteps(PdfCanvas canvas, CaseReportData report) throws IOException {
        canvas.heading("Remediation history");
        for (CaseEvent event : report.file().exposureCase().events()) {
            canvas.strong(Formats.dateTime(event.createdAt()) + "  " + event.kind().displayName(), 0);
            canvas.muted(event.byUser() ? "Stated by the user" : "Recorded by LEAKLENS", INDENT);
            String detail = report.detail(event);
            if (!detail.isEmpty()) {
                canvas.text(detail, INDENT);
            }
        }
    }

    private static void writeRadius(PdfCanvas canvas, BlastRadius radius) throws IOException {
        canvas.heading("Blast radius: " + radius.score() + " of 100");
        for (RiskFactor factor : radius.factors()) {
            canvas.field(factor.name() + " " + factor.points() + "/" + factor.maximum(),
                    factor.explanation());
        }
        canvas.gap(4);
        canvas.muted(BlastRadius.DISCLAIMER, 0);
    }

    private static void writeEvents(PdfCanvas canvas, CaseReportData report) throws IOException {
        canvas.heading("Timeline from Git");
        List<ExposureEvent> events = report.events();
        if (events.isEmpty()) {
            canvas.text("No commit contained this credential.", 0);
        }
        for (ExposureEvent event : events.stream().limit(MAXIMUM_ROWS).toList()) {
            canvas.strong(event.kind().displayName(), 0);
            canvas.text(CaseReportData.describePlace(event)
                    + (event.previousPath().isEmpty() ? "" : " (from " + event.previousPath() + ")"),
                    INDENT);
            String author = report.describeAuthor(event);
            canvas.muted("Commit " + event.commit().hash() + ", "
                    + CaseReportData.describeTime(event)
                    + (author.isEmpty() ? "" : ", " + author), INDENT);
        }
        more(canvas, events.size());
    }

    private static void writePlaces(PdfCanvas canvas, ExposureTimeline timeline)
            throws IOException {
        canvas.heading("Current files");
        if (timeline.current().isEmpty()) {
            canvas.text("No current file contains it.", 0);
        }
        for (CodeLocation location : timeline.current().stream().limit(MAXIMUM_ROWS).toList()) {
            canvas.text(location.relativePath() + ":" + location.lineNumber(), 0);
        }
        more(canvas, timeline.current().size());
        canvas.heading("Branches and tags");
        if (timeline.refs().isEmpty()) {
            canvas.text("No branch or tag leads to it.", 0);
        }
        for (RefExposure ref : timeline.refs().stream().limit(MAXIMUM_ROWS).toList()) {
            canvas.text(ref.ref().kind().displayName() + " " + ref.ref().name() + ": "
                    + (ref.atTip() ? "in its newest commit" : "only in older commits"), 0);
        }
        more(canvas, timeline.refs().size());
    }

    private static void more(PdfCanvas canvas, int size) throws IOException {
        if (size > MAXIMUM_ROWS) {
            canvas.muted((size - MAXIMUM_ROWS) + " more are in the CSV report.", 0);
        }
    }
}
