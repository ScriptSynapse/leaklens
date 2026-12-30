package com.leaklens.controller;

import java.util.function.Consumer;

import com.leaklens.service.ScanListener;

import javafx.concurrent.Task;

/**
 * Checks a project away from the JavaFX thread. Cancelling interrupts its thread, which is the
 * signal the scanner listens for.
 */
class CheckTask<T> extends Task<T> {

    /** What to do. It can fail in every way that a scan can. */
    interface Work<T> {
        T run(ScanListener listener) throws Exception;
    }

    private final Work<T> work;
    private final ProgressRelay<ScanTask.Progress> relay;

    /** @param onProgress called on the JavaFX thread */
    CheckTask(Work<T> work, Consumer<ScanTask.Progress> onProgress) {
        this.work = work;
        this.relay = new ProgressRelay<>(onProgress);
    }

    @Override
    protected T call() throws Exception {
        return work.run(new ScanListener() {
            @Override
            public void onDiscovery(int filesExamined) {
                relay.send(new ScanTask.Progress(ScanTask.Step.FINDING_FILES, filesExamined, 0, 0));
            }

            @Override
            public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                relay.send(new ScanTask.Progress(ScanTask.Step.ANALYSING, filesAnalysed,
                        totalFiles, findings));
            }
        });
    }
}
