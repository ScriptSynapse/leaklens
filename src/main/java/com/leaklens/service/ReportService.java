package com.leaklens.service;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Optional;

import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.ReportException;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanSummary;
import com.leaklens.reports.CaseReportData;
import com.leaklens.reports.ReportData;
import com.leaklens.reports.ReportFormat;

/** Collects the contents of a report and saves it as a file. */
public class ReportService {

    private final HistoryService history;
    private final ExposureCaseService cases;

    ReportService(HistoryService history, ExposureCaseService cases) {
        this.history = history;
        this.cases = cases;
    }

    /**
     * Saves a report, replacing the file if it exists.
     *
     * @param includeNotes whether to include the user's notes, which are free text
     */
    public void export(ScanSummary scan, ReportFormat format, boolean includeNotes, Path file)
            throws DatabaseException, ReportException {
        Optional<ScanSummary> previous = history.findPreviousScan(scan);
        Optional<ScanComparison> comparison = previous.isPresent()
                ? Optional.of(history.compare(previous.get(), scan)) : Optional.empty();
        ReportData report = new ReportData(
                history.findProject(scan.projectId())
                        .orElseThrow(() -> new DatabaseException("This scan no longer exists."))
                        .project(),
                scan, history.findFindings(scan.id()), comparison, includeNotes, Instant.now());
        write(output -> format.createWriter().write(report, output), file);
        history.logReport(scan, format.displayName());
    }

    /**
     * Saves the report of a case, replacing the file if it exists.
     *
     * @param includeNotes   whether to include the user's notes and reasons
     * @param includeAuthors whether to include names and addresses from commits
     */
    public void exportCase(long caseId, ReportFormat format, boolean includeNotes,
            boolean includeAuthors, Path file) throws DatabaseException, ReportException {
        CaseReportData report = new CaseReportData(cases.findCase(caseId)
                .orElseThrow(() -> new DatabaseException("This case no longer exists.")),
                includeNotes, includeAuthors, Instant.now());
        write(output -> format.createCaseWriter().write(report, output), file);
        cases.logReport(report.file().exposureCase(), format.displayName());
    }

    /** Fills a report file. */
    @FunctionalInterface
    private interface Contents {
        void write(OutputStream output) throws IOException;
    }

    /** Writes a temporary file first, so a failure cannot damage an existing report. */
    private static void write(Contents contents, Path file) throws ReportException {
        Path temporary = null;
        try {
            Path target = file.toAbsolutePath();
            Files.createDirectories(target.getParent());
            temporary = Files.createTempFile(target.getParent(), "leaklens-", ".tmp");
            try (OutputStream output = new BufferedOutputStream(Files.newOutputStream(temporary))) {
                contents.write(output);
            }
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ReportException("The report could not be saved.", e);
        } finally {
            // It only still exists if something went wrong, which may also be an unexpected error.
            deleteQuietly(temporary);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            if (file != null) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            // The original problem is more useful to the user than this one.
        }
    }
}
