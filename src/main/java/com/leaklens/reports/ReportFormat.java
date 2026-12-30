package com.leaklens.reports;

import java.util.function.Supplier;

/** File formats for reports. Adding a format only needs a new writer and one line here. */
public enum ReportFormat {

    PDF("PDF", "pdf", PdfReportWriter::new, PdfCaseWriter::new),
    CSV("CSV", "csv", CsvReportWriter::new, CsvCaseWriter::new);

    private final String displayName;
    private final String extension;
    private final Supplier<ReportWriter> writer;
    private final Supplier<CaseReportWriter> caseWriter;

    ReportFormat(String displayName, String extension, Supplier<ReportWriter> writer,
            Supplier<CaseReportWriter> caseWriter) {
        this.displayName = displayName;
        this.extension = extension;
        this.writer = writer;
        this.caseWriter = caseWriter;
    }

    public String displayName() {
        return displayName;
    }

    /** The file extension without its dot. */
    public String extension() {
        return extension;
    }

    public ReportWriter createWriter() {
        return writer.get();
    }

    public CaseReportWriter createCaseWriter() {
        return caseWriter.get();
    }
}
