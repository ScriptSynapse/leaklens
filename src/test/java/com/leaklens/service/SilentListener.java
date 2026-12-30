package com.leaklens.service;

/** For tests that do not look at progress. */
class SilentListener implements ScanListener {

    @Override
    public void onDiscovery(int filesExamined) {
        // Not needed.
    }

    @Override
    public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
        // Not needed.
    }
}
