package com.leaklens.forensics;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
import com.leaklens.model.HistoryGap;
import com.leaklens.model.Investigation;
import com.leaklens.model.InvestigationScope;
import com.leaklens.model.ScanResult;
import com.leaklens.model.SkipReason;
import com.leaklens.scanner.ScanOptions;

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
     * @param scan a scan that has just been made with the same options
     */
    public Investigation investigate(ScanResult scan, TimelineProgress progress)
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
            VersionResults versions = scanner.scan(reader, history, gaps, progress);
            List<ExposureTimeline> timelines = new TimelineBuilder(history, versions,
                    analyzer::hideCredentials).build(scan.findings());
            int unread = (int) scan.discovery().skipped().stream()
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

    private static int countVersions(CommitHistory history) {
        Set<String> blobs = new HashSet<>();
        history.commits().forEach(commit -> commit.changes().stream()
                .filter(change -> !change.blob().isEmpty())
                .forEach(change -> blobs.add(change.blob())));
        return blobs.size();
    }
}
