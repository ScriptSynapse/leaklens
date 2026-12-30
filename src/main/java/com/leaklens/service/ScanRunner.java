package com.leaklens.service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;

import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.LeakLensException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.Project;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanResult;
import com.leaklens.model.ScanStatus;
import com.leaklens.model.ScanSummary;
import com.leaklens.scanner.DirectoryValidator;

/** Scans a folder and records how it ended in the history. */
public class ScanRunner {

    /**
     * A completed scan.
     *
     * @param result  what the scan found, including the files it skipped
     * @param saved   the entry in the scan history
     * @param changes what changed since the project's previous scan, if there was one
     */
    public record Outcome(ScanResult result, ScanSummary saved, Optional<ScanComparison> changes) {
    }

    private final ScanService scans;
    private final HistoryService history;

    public ScanRunner(ScanService scans, HistoryService history) {
        this.scans = scans;
        this.history = history;
    }

    /**
     * Interrupting the current thread cancels the scan, but not while the results are saved.
     *
     * @param folder   path of the folder, as typed by the user
     * @param onSaving called when the scan can no longer be cancelled
     */
    public Outcome run(String folder, ScanListener listener, Runnable onSaving)
            throws LeakLensException {
        // A folder that cannot be scanned was never a scan, so it is not recorded.
        Path directory = new DirectoryValidator().validate(folder);
        Instant startedAt = Instant.now();
        FileCounter counter = new FileCounter(listener);
        ScanResult result;
        try {
            result = scans.scan(directory, counter);
            if (Thread.currentThread().isInterrupted()) {
                throw new ScanCancelledException();
            }
        } catch (ScanCancelledException e) {
            record(directory, startedAt, counter.analysed, ScanStatus.CANCELLED, e);
            throw e;
        } catch (ScanFailedException e) {
            record(directory, startedAt, counter.analysed, ScanStatus.FAILED, e);
            throw e;
        }
        onSaving.run();
        ScanSummary saved = history.save(result);
        Optional<ScanSummary> previous = history.findPreviousScan(saved);
        return new Outcome(result, saved, previous.isPresent()
                ? Optional.of(history.compare(previous.get(), saved)) : Optional.empty());
    }

    /** The reason why the scan ended matters most, so a problem here must not replace it. */
    private void record(Path directory, Instant startedAt, int filesAnalysed, ScanStatus status,
            LeakLensException reason) {
        // Cancelling leaves the thread interrupted, which could disturb the saving.
        boolean interrupted = Thread.interrupted();
        try {
            history.saveUnfinished(Project.fromDirectory(directory), startedAt, filesAnalysed, status);
        } catch (DatabaseException e) {
            reason.addSuppressed(e);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Passes progress on, and remembers how far the scan came. */
    private static class FileCounter implements ScanListener {

        private final ScanListener next;
        private int analysed;

        FileCounter(ScanListener next) {
            this.next = next;
        }

        @Override
        public void onDiscovery(int filesExamined) {
            next.onDiscovery(filesExamined);
        }

        @Override
        public void onAnalysis(int filesAnalysed, int totalFiles, int findings) {
            analysed = filesAnalysed;
            next.onAnalysis(filesAnalysed, totalFiles, findings);
        }
    }
}
