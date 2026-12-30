package com.leaklens.project;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.detection.CustomRuleException;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.ConfigException;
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
import com.leaklens.util.Formats;

/**
 * Checks a project without opening or changing the scan history.
 *
 * <p>Fingerprints are made with a random key that only exists while this object does. They show
 * which findings of one check have the same credential, and are worth nothing afterwards.
 */
public class ProjectCheck {

    private static final int KEY_BYTES = 32;

    private final ProjectConfig config;
    private final LocalDate today;
    private final DetectionEngine engine;
    private final SourceAnalyzer analyzer;
    private final ScanService scans;
    private final StagedCheck stagedCheck;

    /** Creates a check that uses no configuration. */
    public ProjectCheck(ScanOptions options, PathExclusions exclusions) {
        this(options, exclusions, ProjectConfig.NONE, LocalDate.EPOCH);
    }

    /**
     * @param options    which files are scanned. The configuration does not change them
     * @param exclusions files and folders to leave out, together with those in the configuration
     * @param today      date that decides which suppressions have expired
     */
    public ProjectCheck(ScanOptions options, PathExclusions exclusions, ProjectConfig config,
            LocalDate today) {
        this.config = config;
        this.today = today;
        this.engine = DetectionEngine.createDefault(config.rules());
        PathExclusions all = exclusions.and(config.exclusions());
        byte[] key = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(key);
        this.analyzer = new SourceAnalyzer(engine, new Fingerprinter(key));
        this.scans = new ScanService(options, all, analyzer);
        this.stagedCheck = new StagedCheck(options, all, analyzer);
    }

    /** Checks all files in a folder. Interrupting the current thread cancels the check. */
    public CheckReport run(Path folder, ScanListener listener)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException,
            ConfigException {
        Set<String> old = readBaseline(folder); // First, so that a mistake is found at once.
        try {
            ScanResult result = scans.scan(folder, listener);
            return report(result.findings(), Coverage.of(result.discovery()), old);
        } catch (ScanFailedException e) {
            if (e.getCause() instanceof CustomRuleException cause) {
                throw stopped(cause);
            }
            throw e;
        } catch (CustomRuleException e) {
            throw stopped(e);
        }
    }

    /**
     * Checks what the next commit would add to a repository. Only credentials that are not in the
     * last version of the same file are reported.
     *
     * @param folder      top folder of the repository
     * @param environment variables of this program. Git names the list of staged files there
     */
    public CheckReport runStaged(Path folder, Map<String, String> environment)
            throws InvalidDirectoryException, ScanCancelledException, GitHistoryException,
            ConfigException {
        Path project = new DirectoryValidator().validate(folder);
        try {
            StagedCheck.Result result = stagedCheck.run(project, environment);
            // The baseline is not used: a finding here is new, even if its place is not.
            return report(result.findings(), result.coverage(), Set.of());
        } catch (CustomRuleException e) {
            if (Thread.currentThread().isInterrupted()) {
                throw new ScanCancelledException();
            }
            throw stopped(e);
        }
    }

    private static ConfigException stopped(CustomRuleException reason) {
        return new ConfigException(reason.getMessage(), "Make its pattern in " + ProjectConfig.FILE
                + " more specific.");
    }

    private Set<String> readBaseline(Path folder)
            throws InvalidDirectoryException, ConfigException {
        if (config.baseline().isEmpty()) {
            return Set.of();
        }
        Path file = Baseline.locate(new DirectoryValidator().validate(folder),
                config.baseline().get());
        return Baseline.read(file).orElseThrow(() -> new ConfigException(
                "The baseline that " + ProjectConfig.FILE + " names does not exist.",
                "Run \"leaklens baseline\" to create it, or remove \"baseline\" from the file."))
                .findingIds();
    }

    /** Applies the configuration. Nothing disappears without being counted. */
    private CheckReport report(List<Finding> all, Coverage coverage, Set<String> old) {
        Map<String, Suppression> suppressions = new HashMap<>();
        config.suppressions().forEach(item -> suppressions.put(item.findingId(), item));
        List<Finding> active = new ArrayList<>();
        List<Finding> suppressed = new ArrayList<>();
        Set<String> found = new HashSet<>();
        int inBaseline = 0;
        for (Finding finding : all) {
            String id = finding.getPlace().id();
            found.add(id);
            Suppression suppression = suppressions.get(id);
            if (suppression != null && !suppression.isExpired(today)) {
                suppressed.add(withSafePath(finding));
            } else if (suppression == null && old.contains(id)) {
                inBaseline++;
            } else {
                active.add(withSafePath(finding));
            }
        }
        List<String> notices = notices(found, old, coverage);
        // Without a changed severity, this is the order they already have.
        active.sort(Comparator.comparing(finding -> config.severities().getOrDefault(
                finding.getPlace().ruleId(), finding.getSeverity())));
        return new CheckReport(active,
                new Coverage(coverage.filesExamined(), coverage.notExamined().stream()
                        .map(path -> new SkippedPath(
                                analyzer.hideCredentials(path.relativePath()), path.reason()))
                        .toList(), coverage.leftOut(), coverage.staged()),
                engine.descriptions(), new ConfigEffect(config.present(), config.severities(),
                        suppressed, inBaseline, notices));
    }

    /** Lists expired suppressions, and entries that a complete scan shows to be unnecessary. */
    private List<String> notices(Set<String> found, Set<String> old, Coverage coverage) {
        List<String> notices = new ArrayList<>();
        boolean everythingSeen = coverage.isComplete() && !coverage.staged();
        for (Suppression suppression : config.suppressions()) {
            String name = "The suppression of " + suppression.findingId() + " (line "
                    + suppression.line() + ")";
            if (suppression.isExpired(today) && (everythingSeen
                    || found.contains(suppression.findingId()))) {
                notices.add(name + " expired on " + suppression.expires().get() + ".");
            } else if (everythingSeen && !found.contains(suppression.findingId())) {
                notices.add(name + " is not needed any more.");
            }
        }
        long gone = old.stream().filter(id -> !found.contains(id)).count();
        if (everythingSeen && gone > 0) {
            notices.add(Formats.count((int) gone, "finding") + " in the baseline no longer "
                    + (gone == 1 ? "exists" : "exist") + ".");
        }
        return notices;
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
