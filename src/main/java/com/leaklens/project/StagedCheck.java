package com.leaklens.project;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.leaklens.analysis.Exposure;
import com.leaklens.analysis.FindingBuilder;
import com.leaklens.analysis.FindingLimit;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.git.GitHistoryReader;
import com.leaklens.git.GitProgram;
import com.leaklens.git.GitText;
import com.leaklens.git.HistoryLimits;
import com.leaklens.git.StagedChanges;
import com.leaklens.git.StagedFile;
import com.leaklens.model.Coverage;
import com.leaklens.model.Finding;
import com.leaklens.model.HistoryGap;
import com.leaklens.model.SkipReason;
import com.leaklens.model.SkippedPath;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.BinaryContentRule;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.scanner.SourceReader;
import com.leaklens.util.FileTypes;

/** Finds the credentials that the next commit would add to a repository. */
final class StagedCheck {

    /** Somebody waits for this before a commit, so it stops earlier than an investigation. */
    private static final Duration TIME = Duration.ofMinutes(10);

    /** What was found, and how much was examined. */
    record Result(List<Finding> findings, Coverage coverage) {
    }

    private final ScanOptions options;
    private final PathExclusions exclusions;
    private final SourceAnalyzer analyzer;

    StagedCheck(ScanOptions options, PathExclusions exclusions, SourceAnalyzer analyzer) {
        this.options = options;
        this.exclusions = exclusions;
        this.analyzer = analyzer;
    }

    /** @param project real path of the repository's top folder */
    Result run(Path project, Map<String, String> environment)
            throws GitHistoryException, ScanCancelledException {
        Path program = GitProgram.find(project).orElseThrow(() -> new GitHistoryException(
                "Git is not installed, or was not found.",
                "Install Git from git-scm.com, then try again."));
        HistoryLimits usual = HistoryLimits.defaults();
        try (StagedChanges changes = StagedChanges.open(program, project, environment,
                new HistoryLimits(usual.commits(), usual.changes(), usual.totalBytes(), TIME))) {
            return new Run(changes).check();
        } catch (IOException e) {
            throw new GitHistoryException("The staged changes could not be read.",
                    "Check that the folder is still available and that Git works, then try again.", e);
        }
    }

    /** Applies the same choice of files as a scan of the folder. */
    private Optional<SkipReason> findSkipReason(String path) {
        int slash;
        for (int start = 0; (slash = path.indexOf('/', start)) >= 0; start = slash + 1) {
            if (options.excludesDirectory(path.substring(start, slash))) {
                return Optional.of(SkipReason.EXCLUDED_DIRECTORY);
            }
            if (exclusions.matchesFolder(path.substring(0, slash))) {
                return Optional.of(SkipReason.EXCLUDED_PATH);
            }
        }
        return exclusions.matchesFile(path) ? Optional.of(SkipReason.EXCLUDED_PATH)
                : Optional.empty();
    }

    private boolean isSupported(String path) {
        return options.includesExtension(extensionOf(path));
    }

    private static String extensionOf(String path) {
        return FileTypes.extensionOf(path.substring(path.lastIndexOf('/') + 1));
    }

    private List<Exposure> analyse(String path, byte[] content) {
        String extension = extensionOf(path);
        // Never opened. The real name may not even be possible in Windows.
        Path unused = Path.of("staged." + extension);
        return analyzer.analyze(SourceReader.decode(
                new SourceFile(unused, path, extension, content.length), content)).exposures();
    }

    /** One check. The results are collected here while Git supplies the contents. */
    private final class Run {

        private final StagedChanges changes;
        private final List<SkippedPath> skipped = new ArrayList<>();
        private final Map<StagedFile, List<Exposure>> found = new LinkedHashMap<>();
        private int examined;

        private Run(StagedChanges changes) {
            this.changes = changes;
        }

        private Result check() throws IOException, GitHistoryException, ScanCancelledException {
            readStaged(chooseFiles());
            removeKnown();
            FindingLimit limit = new FindingLimit();
            for (Map.Entry<StagedFile, List<Exposure>> entry : found.entrySet()) {
                int all = entry.getValue().size();
                entry.setValue(limit.apply(entry.getValue()));
                if (entry.getValue().size() < all) {
                    examined--;
                    skipped.add(new SkippedPath(GitText.decodeFully(entry.getKey().path()),
                            SkipReason.TOO_MANY_FINDINGS));
                }
            }
            List<Finding> findings = new FindingBuilder().build(
                    found.values().stream().flatMap(List::stream).toList(), true);
            return new Result(findings, Coverage.ofStaged(examined, skipped));
        }

        /** Groups the files by their contents, which several of them can share. */
        private Map<String, List<StagedFile>> chooseFiles()
                throws IOException, GitHistoryException, ScanCancelledException {
            Map<String, List<StagedFile>> chosen = new LinkedHashMap<>();
            for (StagedFile file : changes.files()) {
                String path = GitText.decodeFully(file.path());
                Optional<SkipReason> reason = findSkipReason(path).or(() -> switch (file.kind()) {
                    case LINK -> Optional.of(SkipReason.LINK);
                    case SUBMODULE -> Optional.of(SkipReason.NOT_REGULAR_FILE);
                    default -> Optional.empty();
                });
                if (reason.isPresent()) {
                    skipped.add(new SkippedPath(path, reason.get()));
                } else if (!isSupported(path)) {
                    skipped.add(new SkippedPath(path, SkipReason.UNSUPPORTED_TYPE));
                } else if (file.kind() == StagedFile.Kind.CONFLICT) {
                    skipped.add(new SkippedPath(path, SkipReason.CONFLICT));
                } else {
                    chosen.computeIfAbsent(file.blob(), blob -> new ArrayList<>()).add(file);
                }
            }
            return chosen;
        }

        private void readStaged(Map<String, List<StagedFile>> files)
                throws IOException, GitHistoryException, ScanCancelledException {
            changes.readFiles(files.keySet(), options.maxFileSizeBytes(),
                    new GitHistoryReader.FileVersions() {
                        @Override
                        public void onFile(String blob, byte[] content) {
                            for (StagedFile file : files.get(blob)) {
                                String path = GitText.decodeFully(file.path());
                                if (BinaryContentRule.isBinary(content)) {
                                    skipped.add(new SkippedPath(path, SkipReason.BINARY_CONTENT));
                                    continue;
                                }
                                examined++;
                                List<Exposure> exposures = analyse(path, content);
                                if (!exposures.isEmpty()) {
                                    found.put(file, exposures);
                                }
                            }
                        }

                        @Override
                        public void onUnread(String blob, HistoryGap reason) {
                            files.get(blob).forEach(file -> skipped.add(new SkippedPath(
                                    GitText.decodeFully(file.path()),
                                    reason == HistoryGap.FILE_TOO_LARGE ? SkipReason.TOO_LARGE
                                            : SkipReason.UNREADABLE)));
                        }
                    });
        }

        /**
         * Removes credentials that an earlier version of the same file already has. If that
         * version cannot be read, they are reported.
         */
        private void removeKnown()
                throws IOException, GitHistoryException, ScanCancelledException {
            Map<String, List<StagedFile>> files = new LinkedHashMap<>();
            for (StagedFile file : found.keySet()) {
                for (StagedFile.Version version : file.previous()) {
                    // A file that was not scanned under its old name is new to a scan.
                    String path = GitText.decodeFully(version.path());
                    if (findSkipReason(path).isEmpty() && isSupported(path)) {
                        files.computeIfAbsent(version.blob(), blob -> new ArrayList<>()).add(file);
                    }
                }
            }
            changes.readFiles(files.keySet(), options.maxFileSizeBytes(),
                    new GitHistoryReader.FileVersions() {
                        @Override
                        public void onFile(String blob, byte[] content) {
                            for (StagedFile file : files.get(blob)) {
                                Set<String> known = new HashSet<>();
                                analyse(GitText.decodeFully(file.path()), content).forEach(
                                        exposure -> known.add(exposure.fingerprint()));
                                found.computeIfPresent(file, (key, exposures) -> exposures.stream()
                                        .filter(exposure -> !known.contains(exposure.fingerprint()))
                                        .toList());
                            }
                        }

                        @Override
                        public void onUnread(String blob, HistoryGap reason) {
                            // Everything in the new version counts as new.
                        }
                    });
        }
    }
}
