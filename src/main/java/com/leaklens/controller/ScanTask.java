package com.leaklens.controller;

import com.leaklens.exception.LeakLensException;
import com.leaklens.service.ScanListener;
import com.leaklens.service.ScanRunner;
import com.leaklens.util.Formats;

import javafx.application.Platform;
import javafx.concurrent.Task;

/**
 * Runs a scan away from the JavaFX thread and shows its progress.
 *
 * <p>Cancelling a Task interrupts its thread, which is the signal the scanner listens for.
 */
class ScanTask extends Task<ScanRunner.Outcome> {

    private final ScanRunner runner;
    private final String folder;
    private final Runnable onSaving;

    /** @param onSaving called on the JavaFX thread when the scan can no longer be cancelled */
    ScanTask(ScanRunner runner, String folder, Runnable onSaving) {
        this.runner = runner;
        this.folder = folder;
        this.onSaving = onSaving;
    }

    @Override
    protected ScanRunner.Outcome call() throws LeakLensException {
        updateMessage("Finding files...");
        return runner.run(folder, new ScanListener() {
            @Override
            public void onDiscovery(int filesExamined) {
                updateMessage("Finding files: " + Formats.number(filesExamined) + " examined");
            }

            @Override
            public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                updateProgress(filesAnalysed, totalFiles);
                updateMessage(describe(filesAnalysed, totalFiles, findings));
            }
        }, () -> {
            Platform.runLater(onSaving);
            updateMessage("Saving the results...");
        });
    }

    static String describe(int filesAnalysed, int totalFiles, int findings) {
        return "Analysing " + Formats.number(filesAnalysed) + " of "
                + Formats.count(totalFiles, "file") + ", "
                + Formats.count(findings, "potential credential") + " found so far";
    }
}
