package com.leaklens.forensics;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.leaklens.analysis.KnownCredential;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.git.CommitHistory;
import com.leaklens.git.GitHistoryReader;
import com.leaklens.git.GitProgram;
import com.leaklens.git.GitRepository;
import com.leaklens.git.GitText;
import com.leaklens.git.HistoryLimits;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.Finding;
import com.leaklens.model.HistoryGap;
import com.leaklens.model.Investigation;
import com.leaklens.model.InvestigationScope;
import com.leaklens.model.ScanResult;
import com.leaklens.model.SkipReason;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.scanner.SourceReader;

/** Combines a fresh scan of the current files with the Git history of the same project. */
public class HistoryInvestigator {

    private final SourceAnalyzer analyzer;
    private final ScanOptions options;
    private final HistoryLimits limits;

    public HistoryInvestigator(SourceAnalyzer analyzer, ScanOptions options, HistoryLimits limits) {
        this.analyzer = analyzer;
        this.options = options;
        this.limits = limits;
    }

    /**
     * Interrupting the current thread cancels the work.
     *
     * @param scan  a scan that has just been made with the same options
     * @param known credentials from earlier investigations. They are searched for by value too
     */
    public Investigation investigate(ScanResult scan, Map<String, KnownCredential> known,
            TimelineProgress progress)
            throws GitHistoryException, ScanCancelledException {
        Path project = scan.project().rootDirectory();
        GitRepository repository = GitRepository.open(project);
        Path program = GitProgram.find(project).orElseThrow(() -> new GitHistoryException(
                "Git is not installed, or was not found.",
                "Install Git for Windows from git-scm.com, then start LEAKLENS again."));
        HistoryScanner scanner = new HistoryScanner(analyzer, options);
        try (GitHistoryReader reader = GitHistoryReader.open(program, repository, limits)) {
            CommitHistory history = reader.readCommits(scanner::includes);
            Map<HistoryGap, Integer> gaps = new EnumMap<>(HistoryGap.class);
            gaps.putAll(history.gaps());
            VersionResults versions = scanner.scan(reader, history,
                    withFindings(known, scan), gaps, progress);
            Map<String, KnownCredential> all = withFindings(known, scan);
            versions.sightings().values().forEach(found -> found.forEach(sighting ->
                    all.putIfAbsent(sighting.fingerprint(), new KnownCredential(sighting.type(),
                            sighting.maskedPreview()))));
            int[] unreadable = {0};
            List<CurrentSighting> current = findCurrent(scan, all, unreadable);
            List<ExposureTimeline> timelines = new TimelineBuilder(history, versions,
                    analyzer::hideCredentials).build(current);
            int unread = unreadable[0] + (int) scan.discovery().skipped().stream()
                    .filter(skipped -> skipped.reason() == SkipReason.TOO_LARGE
                            || skipped.reason() == SkipReason.UNREADABLE).count();
            if (unread > 0) {
                gaps.put(HistoryGap.CURRENT_FILE_NOT_READ, unread);
            }
            return new Investigation(scan.project(), scan.startedAt(), Instant.now(),
                    new InvestigationScope(options.extensions(), options.excludedDirectories(),
                            options.maxFileSizeBytes()),
                    analyzer.hideCredentials(GitText.clean(repository.headBranch())),
                    history.commits().size(), countVersions(history), gaps, timelines);
        } catch (IOException e) {
            throw new GitHistoryException("The Git history could not be read.",
                    "Check that the folder is still available and that Git works, then try again.", e);
        }
    }

    private static Map<String, KnownCredential> withFindings(Map<String, KnownCredential> known,
            ScanResult scan) {
        Map<String, KnownCredential> all = new HashMap<>(known);
        scan.findings().forEach(finding -> all.putIfAbsent(finding.getFingerprint(),
                new KnownCredential(finding.getType(), finding.getMaskedPreview())));
        return all;
    }

    /** Combines the findings of the scan with known values that have a harmless name. */
    private List<CurrentSighting> findCurrent(ScanResult scan,
            Map<String, KnownCredential> known, int[] unreadable) throws ScanCancelledException {
        List<CurrentSighting> current = new ArrayList<>();
        Set<String> found = new HashSet<>();
        for (Finding finding : scan.findings()) {
            current.add(new CurrentSighting(finding.getRelativePath(), new Sighting(
                    finding.getFingerprint(), finding.getType(), finding.getMaskedPreview(),
                    finding.getLineNumber(), false), finding.getRiskScore()));
            found.add(finding.getFingerprint() + finding.getLineNumber() + ":"
                    + finding.getRelativePath());
        }
        if (!known.isEmpty()) {
            SourceReader reader = new SourceReader(options.maxFileSizeBytes());
            for (SourceFile file : scan.discovery().files()) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new ScanCancelledException();
                }
                try {
                    analyzer.findKnown(reader.read(file), known.keySet())
                            .forEach((fingerprint, lines) -> lines.stream()
                                    .filter(line -> !found.contains(
                                            fingerprint + line + ":" + file.relativePath()))
                                    .forEach(line -> current.add(new CurrentSighting(
                                            file.relativePath(), new Sighting(fingerprint,
                                                    known.get(fingerprint).type(),
                                                    known.get(fingerprint).maskedPreview(),
                                                    line, true), 0))));
                } catch (IOException e) {
                    unreadable[0]++; // It changed or disappeared since the scan.
                }
            }
        }
        current.sort(Comparator.comparing(CurrentSighting::path)
                .thenComparing(item -> item.sighting().lineNumber()));
        return current;
    }

    private static int countVersions(CommitHistory history) {
        Set<String> blobs = new HashSet<>();
        history.commits().forEach(commit -> commit.changes().stream()
                .filter(change -> !change.blob().isEmpty())
                .forEach(change -> blobs.add(change.blob())));
        return blobs.size();
    }
}
