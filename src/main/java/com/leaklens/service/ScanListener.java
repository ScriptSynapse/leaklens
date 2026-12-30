package com.leaklens.service;

/**
 * Receives progress during a scan. Calls arrive on the thread that started the scan, so a user
 * interface must pass them on to its own thread.
 */
public interface ScanListener {

    /** Called while files are being found. The total is not known yet. */
    void onDiscovery(int filesExamined);

    /**
     * Called after each file is analysed.
     *
     * @param findings number of potential credentials found so far
     */
    void onAnalysis(int filesAnalysed, int totalFiles, int findings);
}
