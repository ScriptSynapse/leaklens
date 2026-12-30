package com.leaklens.reports;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/** Writes rows that spreadsheet programs show correctly and never run. */
final class CsvRows {

    /** Tells Excel that the file is UTF-8. Without it, names such as "résumé" are garbled. */
    private static final char BYTE_ORDER_MARK = '\uFEFF';

    private CsvRows() {
    }

    static Writer open(OutputStream output) throws IOException {
        Writer writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
        writer.write(BYTE_ORDER_MARK);
        return writer;
    }

    static void write(Writer writer, List<?> values) throws IOException {
        writer.write(values.stream().map(CsvRows::cell).collect(Collectors.joining(",")));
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
