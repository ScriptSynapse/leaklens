package com.leaklens.project;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;

import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.Coverage;
import com.leaklens.model.Finding;
import com.leaklens.model.ScanResult;
import com.leaklens.model.SkippedPath;
import com.leaklens.scanner.DirectoryValidator;
import com.leaklens.scanner.PathExclusions;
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

    private final DetectionEngine engine = DetectionEngine.createDefault();
    private final SourceAnalyzer analyzer;
    private final ScanService scans;
    private final StagedCheck stagedCheck;

    public ProjectCheck(ScanOptions options, PathExclusions exclusions) {
        byte[] key = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(key);
        this.analyzer = new SourceAnalyzer(engine, new Fingerprinter(key));
        this.scans = new ScanService(options, exclusions, analyzer);
        this.stagedCheck = new StagedCheck(options, exclusions, analyzer);
    }

    /** Checks all files in a folder. Interrupting the current thread cancels the check. */
    public CheckReport run(Path folder, ScanListener listener)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException {
        ScanResult result = scans.scan(folder, listener);
        return report(result.findings(), Coverage.of(result.discovery()));
    }

    /**
     * Checks what the next commit would add to a repository. Only credentials that are not in the
     * last version of the same file are reported.
     *
     * @param folder      top folder of the repository
     * @param environment variables of this program. Git names the list of staged files there
     */
    public CheckReport runStaged(Path folder, Map<String, String> environment)
            throws InvalidDirectoryException, ScanCancelledException, GitHistoryException {
        StagedCheck.Result result = stagedCheck.run(
                new DirectoryValidator().validate(folder), environment);
        return report(result.findings(), result.coverage());
    }

    private CheckReport report(List<Finding> findings, Coverage coverage) {
        return new CheckReport(findings.stream().map(this::withSafePath).toList(),
                new Coverage(coverage.filesExamined(), coverage.notExamined().stream()
                        .map(path -> new SkippedPath(
                                analyzer.hideCredentials(path.relativePath()), path.reason()))
                        .toList(), coverage.leftOut(), coverage.staged()),
                engine.descriptions());
    }

    /** The name of a file can contain a credential too, and reports go to logs and other tools. */
    private Finding withSafePath(Finding finding) {
        String path = analyzer.hideCredentials(finding.getRelativePath());
        return path.equals(finding.getRelativePath()) ? finding
                : new Finding(finding.getType(), path, finding.getLineNumber(),
                        finding.getConfidence(), finding.getMaskedPreview(), finding.getRisk(),
                        finding.getFingerprint(), finding.getPlace());
    }
}
