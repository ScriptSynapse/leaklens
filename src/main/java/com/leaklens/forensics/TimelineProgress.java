package com.leaklens.forensics;

/** Receives progress while the Git history is examined. */
@FunctionalInterface
public interface TimelineProgress {

    /** Called for each old file version, on the thread that started the work. */
    void onVersion(int finished, int total);

    /** Called when the work can no longer be cancelled. */
    default void onSaving() {
        // Not every caller needs to know.
    }
}
