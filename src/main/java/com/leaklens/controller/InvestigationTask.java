package com.leaklens.controller;

import java.util.function.Consumer;

import com.leaklens.exception.LeakLensException;
import com.leaklens.forensics.TimelineProgress;
import com.leaklens.model.SavedInvestigation;
import com.leaklens.service.ExposureTimelineService;
import com.leaklens.service.ScanListener;
import com.leaklens.util.Formats;

import javafx.concurrent.Task;

/** Investigates a repository away from the JavaFX thread. Cancelling interrupts its thread. */
class InvestigationTask extends Task<SavedInvestigation> {

    /**
     * How far the investigation is.
     *
     * @param text  what it is doing
     * @param share from 0 to 1, or -1 while that is not known
     * @param last  whether it can no longer be cancelled
     */
    record Progress(String text, double share, boolean last) {
    }

    private final ExposureTimelineService timelines;
    private final String folder;
    private final ProgressRelay<Progress> relay;

    /** @param onProgress called on the JavaFX thread */
    InvestigationTask(ExposureTimelineService timelines, String folder,
            Consumer<Progress> onProgress) {
        this.timelines = timelines;
        this.folder = folder;
        this.relay = new ProgressRelay<>(onProgress);
    }

    @Override
    protected SavedInvestigation call() throws LeakLensException {
        relay.send(new Progress("Finding files...", -1, false));
        return timelines.investigate(folder, new ScanListener() {
            @Override
            public void onDiscovery(int filesExamined) {
                relay.send(new Progress("Finding files: " + Formats.number(filesExamined), -1,
                        false));
            }

            @Override
            public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
                relay.send(filesAnalysed == totalFiles
                        ? new Progress("Reading the Git history...", -1, false)
                        : describe("Current files", filesAnalysed, totalFiles));
            }
        }, new TimelineProgress() {
            @Override
            public void onVersion(int finished, int total) {
                // Every version is examined twice, so a share is clearer than a count.
                relay.send(new Progress("Examining old file versions: "
                        + finished * 100L / Math.max(1, total) + "%",
                        (double) finished / Math.max(1, total), false));
            }

            @Override
            public void onSaving() {
                relay.send(new Progress("Saving the results...", -1, true));
            }
        });
    }

    private static Progress describe(String what, int finished, int total) {
        return new Progress(what + ": " + Formats.number(finished) + " of "
                + Formats.number(total), (double) finished / total, false);
    }
}
