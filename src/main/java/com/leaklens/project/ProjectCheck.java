package com.leaklens.project;

import java.nio.file.Path;
import java.security.SecureRandom;

import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.Coverage;
import com.leaklens.model.ScanResult;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.ScanListener;
import com.leaklens.service.ScanService;

/**
 * Checks a project without opening or changing the scan history.
 *
 * <p>Fingerprints are made with a random key that only exists while this object does. They show
 * which findings of one check have the same credential, and are worth nothing afterwards.
 */
public class ProjectCheck {

    private static final int KEY_BYTES = 32;

    private final ScanService scans;

    public ProjectCheck(ScanOptions options) {
        byte[] key = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(key);
        this.scans = new ScanService(options,
                new SourceAnalyzer(DetectionEngine.createDefault(), new Fingerprinter(key)));
    }

    /** Checks all files in a folder. Interrupting the current thread cancels the check. */
    public CheckReport run(Path folder, ScanListener listener)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException {
        ScanResult result = scans.scan(folder, listener);
        return new CheckReport(result.findings(), Coverage.of(result.discovery()));
    }
}
