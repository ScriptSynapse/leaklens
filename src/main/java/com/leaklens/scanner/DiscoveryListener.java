package com.leaklens.scanner;

/** Receives progress while files are being discovered. */
@FunctionalInterface
public interface DiscoveryListener {

    /**
     * Called after each file is examined, on the thread that is running discovery.
     *
     * @param filesExamined number of files examined so far, including skipped files
     * @param relativePath  file that was just examined
     */
    void onFileExamined(int filesExamined, String relativePath);
}
