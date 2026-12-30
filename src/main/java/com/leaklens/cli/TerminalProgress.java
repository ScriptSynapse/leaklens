package com.leaklens.cli;

import java.io.PrintStream;

import com.leaklens.service.ScanListener;
import com.leaklens.util.Formats;

/**
 * Shows in one line of a terminal how far a scan is. Without a terminal it shows nothing, because
 * a log would get thousands of lines.
 */
final class TerminalProgress implements ScanListener {

    /** Most scans are faster, and then a line that appears for a moment only disturbs. */
    private static final long FIRST_AFTER_NANOS = 500_000_000;
    private static final long EVERY_NANOS = 100_000_000;

    private final PrintStream terminal;
    private final boolean shown;
    private long next = System.nanoTime() + FIRST_AFTER_NANOS;
    private int width;

    /** @param shown whether the stream is a terminal */
    TerminalProgress(PrintStream terminal, boolean shown) {
        this.terminal = terminal;
        this.shown = shown;
    }

    @Override
    public void onDiscovery(int filesExamined) {
        if (isDue()) {
            show("Finding files: " + Formats.number(filesExamined));
        }
    }

    @Override
    public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
        if (isDue()) {
            show("Files searched: " + Formats.number(filesAnalysed) + " of "
                    + Formats.number(totalFiles));
        }
    }

    /** Removes the line, so that the next text starts in an empty one. */
    void clear() {
        if (width > 0) {
            terminal.print("\r" + " ".repeat(width) + "\r");
            terminal.flush();
            width = 0;
        }
    }

    private boolean isDue() {
        return shown && System.nanoTime() - next >= 0;
    }

    private void show(String text) {
        // Spaces cover the rest of a longer line.
        terminal.print("\r" + text + " ".repeat(Math.max(0, width - text.length())));
        terminal.flush();
        width = Math.max(width, text.length());
        next = System.nanoTime() + EVERY_NANOS;
    }
}
