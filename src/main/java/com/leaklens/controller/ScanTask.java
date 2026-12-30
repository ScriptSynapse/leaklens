package com.leaklens.controller;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.leaklens.exception.LeakLensException;
import com.leaklens.service.ScanListener;
import com.leaklens.service.ScanRunner;

import javafx.application.Platform;
import javafx.concurrent.Task;

/**
 * Runs a scan away from the JavaFX thread and reports its progress.
 *
 * <p>Cancelling a Task interrupts its thread, which is the signal the scanner listens for.
 */
class ScanTask extends Task<ScanRunner.Outcome> {

    /** What the scan is doing. */
    enum Step { FINDING_FILES, ANALYSING, SAVING }

    /**
     * How far the scan is.
     *
     * @param files    files examined while finding them, and later files analysed
     * @param total    files to analyse, or 0 while that is not known
     * @param findings potential credentials found so far
     */
    record Progress(Step step, int files, int total, int findings) {
    }

    private final ScanRunner runner;
    private final String folder;
    private final Consumer<Progress> onProgress;
    /** The newest progress that is not on the screen yet. */
    private final AtomicReference<Progress> waiting = new AtomicReference<>();
    private Progress latest = new Progress(Step.FINDING_FILES, 0, 0, 0);

    /** @param onProgress called on the JavaFX thread */
    ScanTask(ScanRunner runner, String folder, Consumer<Progress> onProgress) {
        this.runner = runner;
        this.folder = folder;
        this.onProgress = onProgress;
    }

    @Override
    protected ScanRunner.Outcome call() throws LeakLensException {
        publish(latest);
        return runner.run(folder, new ScanListener() {
            @Override
            public void onDiscovery(int filesExamined) {
                publish(new Progress(Step.FINDING_FILES, filesExamined, 0, 0));
            }

            @Override
            public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                publish(new Progress(Step.ANALYSING, filesAnalysed, totalFiles, findings));
            }
        }, () -> publish(new Progress(Step.SAVING, latest.files(), latest.total(),
                latest.findings())));
    }

    /**
     * Thousands of files a second would flood the JavaFX thread. A new update is only sent once
     * the one before it is on the screen, and it then shows the newest numbers.
     */
    private void publish(Progress progress) {
        latest = progress;
        if (waiting.getAndSet(progress) == null) {
            Platform.runLater(() -> onProgress.accept(waiting.getAndSet(null)));
        }
    }
}
