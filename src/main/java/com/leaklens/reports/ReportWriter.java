package com.leaklens.reports;

import java.io.IOException;
import java.io.OutputStream;

/** Writes a report in one file format. */
public interface ReportWriter {

    void write(ReportData report, OutputStream output) throws IOException;
}
