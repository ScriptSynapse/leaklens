package com.leaklens.forensics;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;

import com.leaklens.analysis.Exposure;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.git.CommitChanges;
import com.leaklens.git.CommitHistory;
import com.leaklens.git.FileChange;
import com.leaklens.git.GitHistoryReader;
import com.leaklens.git.GitText;
import com.leaklens.model.HistoryGap;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.BinaryContentRule;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.scanner.SourceReader;
import com.leaklens.util.FileTypes;

/** Examines every old file version of a repository once, however many commits contain it. */
class HistoryScanner {

    private static final int MAXIMUM_THREADS = 4;
    /** Versions in memory at once. Reading waits when the analysis cannot keep up. */
    private static final int MAXIMUM_WAITING = 16;

    private final SourceAnalyzer analyzer;
    private final ScanOptions options;

    HistoryScanner(SourceAnalyzer analyzer, ScanOptions options) {
        this.analyzer = analyzer;
        this.options = options;
    }

    /** Applies the same choice of files as a scan of the current files. */
    boolean includes(String path) {
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            if (options.excludesDirectory(parts[i])) {
                return false;
            }
        }
        return options.includesExtension(FileTypes.extensionOf(parts[parts.length - 1]));
    }

    /**
     * @param gaps     receives what could not be read
     * @param progress receives the number of finished versions and the total
     */
    VersionResults scan(GitHistoryReader reader, CommitHistory history,
            Map<HistoryGap, Integer> gaps, TimelineProgress progress)
            throws IOException, GitHistoryException, ScanCancelledException {
        Map<String, Set<String>> extensions = findVersions(history);
        Map<FileVersion, List<Exposure>> exposures = new ConcurrentHashMap<>();
        Set<String> unread = new HashSet<>();
        List<Future<?>> tasks = new ArrayList<>();
        Semaphore waiting = new Semaphore(MAXIMUM_WAITING);
        ExecutorService executor = Executors.newFixedThreadPool(
                Math.min(MAXIMUM_THREADS, Runtime.getRuntime().availableProcessors()));
        try {
            int[] finished = {0};
            reader.readFiles(extensions.keySet(), options.maxFileSizeBytes(),
                    new GitHistoryReader.FileVersions() {
                        @Override
                        public void onFile(String blob, byte[] content) throws InterruptedException {
                            waiting.acquire();
                            tasks.add(executor.submit(() -> {
                                try {
                                    analyse(blob, content, extensions.get(blob), exposures);
                                } finally {
                                    waiting.release();
                                }
                            }));
                            progress.onVersion(++finished[0], extensions.size());
                        }

                        @Override
                        public void onUnread(String blob, HistoryGap reason) {
                            unread.add(blob);
                            gaps.merge(reason, 1, Integer::sum);
                            progress.onVersion(++finished[0], extensions.size());
                        }
                    });
            for (Future<?> task : tasks) {
                task.get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScanCancelledException();
        } catch (ExecutionException e) {
            // The cause is kept out of the message, because it could describe the file's text.
            throw new GitHistoryException("An old version of a file could not be analysed.",
                    "Exclude its folder or file type in the settings, then try again.",
                    e.getCause());
        } finally {
            executor.shutdownNow();
        }
        return new VersionResults(exposures, unread);
    }

    /** Lists the different versions in the order they appeared, with the types they had. */
    private static Map<String, Set<String>> findVersions(CommitHistory history) {
        Map<String, Set<String>> versions = new LinkedHashMap<>();
        for (CommitChanges commit : history.commits()) {
            for (FileChange change : commit.changes()) {
                if (!change.blob().isEmpty()) {
                    versions.computeIfAbsent(change.blob(), blob -> new LinkedHashSet<>())
                            .add(extensionOf(change.path()));
                }
            }
        }
        return versions;
    }

    static String extensionOf(String path) {
        String name = GitText.decode(path);
        return FileTypes.extensionOf(name.substring(name.lastIndexOf('/') + 1));
    }

    private void analyse(String blob, byte[] content, Set<String> extensions,
            Map<FileVersion, List<Exposure>> exposures) {
        if (BinaryContentRule.isBinary(content)) {
            return;
        }
        for (String extension : extensions) {
            // The real path is not needed, and one version can have several.
            String name = "version." + extension;
            List<Exposure> found = analyzer.analyze(SourceReader.decode(
                    new SourceFile(Path.of(name), name, extension, content.length), content))
                    .exposures();
            if (!found.isEmpty()) {
                exposures.put(new FileVersion(blob, extension), found);
            }
        }
    }
}
