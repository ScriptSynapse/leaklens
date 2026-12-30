package com.leaklens.controller;

import java.util.Optional;

import com.leaklens.exception.LeakLensException;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanResult;
import com.leaklens.model.ScanSummary;
import com.leaklens.scanner.DirectoryValidator;
import com.leaklens.service.ApplicationServices;
import com.leaklens.service.ScanListener;
import com.leaklens.util.Formats;

import javafx.application.Platform;
import javafx.concurrent.Task;

/**
 * Scans a folder and saves the result, away from the JavaFX thread.
 *
 * <p>Cancelling a Task interrupts its thread, which is the signal the scanner listens for.
 */
class ScanTask extends Task<ScanTask.Outcome> {

    /**
     * A finished scan.
     *
     * @param result  what the scan found, including the files it skipped
     * @param saved   the entry in the scan history
     * @param changes what changed since the project's previous scan, if there was one
     */
    record Outcome(ScanResult result, ScanSummary saved, Optional<ScanComparison> changes) {
    }

    private final ApplicationServices services;
    private final String folder;
    private final Runnable onSaving;

    /** @param onSaving called on the JavaFX thread when the scan can no longer be cancelled */
    ScanTask(ApplicationServices services, String folder, Runnable onSaving) {
        this.services = services;
        this.folder = folder;
        this.onSaving = onSaving;
    }

    @Override
    protected Outcome call() throws LeakLensException {
        updateMessage("Finding files...");
        ScanResult result = services.scans().scan(new DirectoryValidator().validate(folder),
                new ScanListener() {
                    @Override
                    public void onDiscovery(int filesExamined) {
                        updateMessage("Finding files: " + Formats.number(filesExamined) + " examined");
                    }

                    @Override
                    public void onAnalysis(int filesAnalysed, int totalFiles) {
                        updateProgress(filesAnalysed, totalFiles);
                        updateMessage("Analysing " + Formats.number(filesAnalysed) + " of "
                                + Formats.count(totalFiles, "file"));
                    }
                });
        if (isCancelled()) {
            return null;
        }
        Platform.runLater(onSaving);
        updateMessage("Saving the results...");
        ScanSummary saved = services.history().save(result);
        Optional<ScanSummary> previous = services.history().findPreviousScan(saved);
        return new Outcome(result, saved, previous.isPresent()
                ? Optional.of(services.history().compare(previous.get(), saved)) : Optional.empty());
    }
}
