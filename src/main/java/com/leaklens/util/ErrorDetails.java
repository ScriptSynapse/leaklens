package com.leaklens.util;

/** Describes an unexpected error for whoever has to fix it. */
public final class ErrorDetails {

    private static final int MAXIMUM_CAUSES = 5;
    private static final int MAXIMUM_LINES = 25;

    private ErrorDetails() {
    }

    /**
     * Returns the kinds of error and the places in the code where they happened. Their messages
     * are left out on purpose, because they can quote text from a scanned file.
     */
    public static String describe(Throwable error) {
        StringBuilder text = new StringBuilder();
        Throwable current = error;
        for (int i = 0; current != null && i < MAXIMUM_CAUSES; i++) {
            text.append(i == 0 ? "" : "Caused by ").append(current.getClass().getName()).append('\n');
            StackTraceElement[] trace = current.getStackTrace();
            for (int line = 0; line < Math.min(trace.length, MAXIMUM_LINES); line++) {
                text.append("    at ").append(trace[line]).append('\n');
            }
            current = current.getCause();
        }
        return text.toString();
    }
}
