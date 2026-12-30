package com.leaklens.reports;

import java.io.IOException;
import java.io.OutputStream;

/** Writes the report of a case in one file format. */
public interface CaseReportWriter {

    void write(CaseReportData report, OutputStream output) throws IOException;
}
