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
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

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
import com.leaklens.service.CleanFiles;
import com.leaklens.service.ScanListener;
import com.leaklens.service.ScanService;
import com.leaklens.util.Formats;

/**
 * Checks a project without opening or changing the scan history.
 *
 * <p>Fingerprints are usually made with a random key that only exists while this object does. They
 * show which findings of one check have the same credential, and are worth nothing afterwards.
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
        this(options, exclusions, config, today, new Fingerprinter(randomKey()));
    }

    /**
     * For a program that can compare the credentials with others it knows.
     *
     * @param fingerprinter makes the fingerprints of the findings
     */
    public ProjectCheck(ScanOptions options, PathExclusions exclusions, ProjectConfig config,
            LocalDate today, Fingerprinter fingerprinter) {
        this.config = config;
        this.today = today;
        this.engine = DetectionEngine.createDefault(config.rules());
        PathExclusions all = exclusions.and(config.exclusions());
        this.analyzer = new SourceAnalyzer(engine, fingerprinter);
        this.scans = new ScanService(options, all, analyzer);
        this.stagedCheck = new StagedCheck(options, all, analyzer);
    }

    private static byte[] randomKey() {
        byte[] key = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(key);
        return key;
    }

    /** Checks all files in a folder. Interrupting the current thread cancels the check. */
    public CheckReport run(Path folder, ScanListener listener)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException,
            ConfigException {
        return run(folder, listener, Optional.empty());
    }

    /** @param cleanFiles files that need no new search. They never change the report */
    public CheckReport run(Path folder, ScanListener listener, Optional<CleanFiles> cleanFiles)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException,
            ConfigException {
        List<Baseline.Entry> old = readBaseline(folder); // First, so that a mistake is found at once.
        try {
            ScanResult result = scans.scan(folder, listener, cleanFiles);
            return report(result.findings(), Coverage.of(result.discovery()), old,
                    result.discovery().skipped());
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
            return report(result.findings(), result.coverage(), List.of(), List.of());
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

    private List<Baseline.Entry> readBaseline(Path folder)
            throws InvalidDirectoryException, ConfigException {
        if (config.baseline().isEmpty()) {
            return List.of();
        }
        Path file = Baseline.locate(new DirectoryValidator().validate(folder),
                config.baseline().get());
        return Baseline.read(file).orElseThrow(() -> new ConfigException(
                "The baseline that " + ProjectConfig.FILE + " names does not exist.",
                "Run \"leaklens baseline\" to create it, or remove \"baseline\" from the file."))
                .entries();
    }

    /** Applies the configuration. Nothing disappears without being counted. */
    private CheckReport report(List<Finding> all, Coverage coverage, List<Baseline.Entry> old,
            List<SkippedPath> skipped) {
        Set<String> oldIds = old.stream().map(Baseline.Entry::id).collect(Collectors.toSet());
        Map<String, Suppression> suppressions = new HashMap<>();
        config.suppressions().forEach(item -> suppressions.put(item.findingId(), item));
        List<Finding> active = new ArrayList<>();
        List<Finding> suppressed = new ArrayList<>();
        Set<String> found = new HashSet<>();
        List<Finding> existing = new ArrayList<>();
        for (Finding finding : all) {
            String id = finding.getPlace().id();
            found.add(id);
            Suppression suppression = suppressions.get(id);
            if (suppression != null && !suppression.isExpired(today)) {
                suppressed.add(withSafePath(finding));
            } else if (suppression == null && oldIds.contains(id)) {
                existing.add(withSafePath(finding));
            } else {
                active.add(withSafePath(finding));
            }
        }
        BaselineMatch baseline = match(existing, old, found, skipped);
        List<String> notices = notices(found, baseline, coverage);
        // Without a changed severity, this is the order they already have.
        active.sort(Comparator.comparing(finding -> config.severities().getOrDefault(
                finding.getPlace().ruleId(), finding.getSeverity())));
        return new CheckReport(active,
                new Coverage(coverage.filesExamined(), coverage.notExamined().stream()
                        .map(path -> new SkippedPath(
                                analyzer.hideCredentials(path.relativePath()), path.reason()))
                        .toList(), coverage.leftOut(), coverage.staged()),
                engine.descriptions(), new ConfigEffect(config.present(), config.severities(),
                        suppressed, baseline, notices));
    }

    /** Finds out what became of the old findings. Nothing counts as resolved without a look. */
    private BaselineMatch match(List<Finding> existing, List<Baseline.Entry> old,
            Set<String> found, List<SkippedPath> skipped) {
        PathSet notSeen = new PathSet();
        skipped.forEach(path -> notSeen.add(analyzer.hideCredentials(path.relativePath())));
        List<Baseline.Entry> resolved = new ArrayList<>();
        List<Baseline.Entry> notChecked = new ArrayList<>();
        for (Baseline.Entry entry : old) {
            if (!found.contains(entry.id())) {
                boolean seen = engine.descriptions().containsKey(entry.rule())
                        && !notSeen.covers(entry.path());
                (seen ? resolved : notChecked).add(entry);
            }
        }
        return new BaselineMatch(existing, resolved, notChecked);
    }

    /** Lists expired suppressions, and entries that a complete scan shows to be unnecessary. */
    private List<String> notices(Set<String> found, BaselineMatch baseline,
            Coverage coverage) {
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
        int gone = baseline.resolved().size();
        if (everythingSeen && gone > 0) {
            notices.add(Formats.count(gone, "finding") + " in the baseline no longer "
                    + (gone == 1 ? "exists" : "exist") + ".");
        }
        int unknown = baseline.notChecked().size();
        if (unknown > 0) {
            notices.add(Formats.count(unknown, "finding") + " in the baseline "
                    + (unknown == 1 ? "was" : "were") + " not checked, because the file was not "
                    + "examined or the rule does not exist any more.");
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
