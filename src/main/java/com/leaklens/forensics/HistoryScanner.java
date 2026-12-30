package com.leaklens.forensics;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

import com.leaklens.analysis.KnownCredential;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.git.CommitChanges;
import com.leaklens.git.CommitHistory;
import com.leaklens.git.FileChange;
import com.leaklens.git.FileChoice;
import com.leaklens.git.GitHistoryReader;
import com.leaklens.git.GitText;
import com.leaklens.model.HistoryGap;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.BinaryContentRule;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.scanner.SourceReader;
import com.leaklens.scanner.SourceText;
import com.leaklens.util.FileTypes;

/** Examines every old file version of a repository once, however many commits contain it. */
class HistoryScanner implements FileChoice {

    private static final int MAXIMUM_THREADS = 4;
    /** Versions in memory at once. Reading waits when the analysis cannot keep up. */
    private static final int MAXIMUM_WAITING = 16;
    /** Credentials in all versions together. A timeline could not show this many either. */
    private static final int MAXIMUM_SIGHTINGS = 1_000_000;

    /** A credential in a line. */
    private record Place(String fingerprint, int line) {
    }

    private final SourceAnalyzer analyzer;
    private final ScanOptions options;
    /** The same credential can be in thousands of versions, but its text is only stored once. */
    private final Map<String, String> fingerprints = new ConcurrentHashMap<>();
    private final AtomicInteger sightingCount = new AtomicInteger();

    HistoryScanner(SourceAnalyzer analyzer, ScanOptions options) {
        this.analyzer = analyzer;
        this.options = options;
    }

    @Override
    public boolean includesFolder(String name) {
        return !options.excludesDirectory(name);
    }

    /** Applies the same choice of files as a scan of the current files. */
    @Override
    public boolean includesFile(String name) {
        return options.includesExtension(FileTypes.extensionOf(name));
    }

    /**
     * Reads the versions twice: first to detect credentials, and then to look for the same
     * values under names that say nothing.
     *
     * @param known    credentials from elsewhere to look for as well
     * @param gaps     receives what could not be read
     * @param progress receives the number of finished versions and the total
     */
    VersionResults scan(GitHistoryReader reader, CommitHistory history,
            Map<String, KnownCredential> known, Map<HistoryGap, Integer> gaps,
            TimelineProgress progress)
            throws IOException, GitHistoryException, ScanCancelledException {
        Map<String, Set<String>> versions = findVersions(history);
        Map<FileVersion, List<Sighting>> sightings = new ConcurrentHashMap<>();
        Set<String> unread = new HashSet<>();
        int total = versions.size() * 2;
        read(reader, versions, unread, gaps, finished -> progress.onVersion(finished, total),
                (version, source) -> addDetected(version, source, sightings));

        Map<String, KnownCredential> all = new HashMap<>(known);
        sightings.values().forEach(found -> found.forEach(sighting -> all.putIfAbsent(
                sighting.fingerprint(),
                new KnownCredential(sighting.type(), sighting.maskedPreview()))));
        if (!all.isEmpty()) {
            read(reader, versions, unread, gaps,
                    finished -> progress.onVersion(versions.size() + finished, total),
                    (version, source) -> addKnown(version, source, all, sightings));
        }
        return new VersionResults(sightings, unread);
    }

    private void read(GitHistoryReader reader, Map<String, Set<String>> versions,
            Set<String> unread, Map<HistoryGap, Integer> gaps, IntConsumer progress,
            BiConsumer<FileVersion, SourceText> analysis)
            throws IOException, GitHistoryException, ScanCancelledException {
        List<String> blobs = versions.keySet().stream()
                .filter(blob -> !unread.contains(blob)).toList();
        List<Future<?>> tasks = new ArrayList<>();
        Semaphore waiting = new Semaphore(MAXIMUM_WAITING);
        ExecutorService executor = Executors.newFixedThreadPool(
                Math.min(MAXIMUM_THREADS, Runtime.getRuntime().availableProcessors()));
        try {
            int[] finished = {0};
            reader.readFiles(blobs, options.maxFileSizeBytes(),
                    new GitHistoryReader.FileVersions() {
                        @Override
                        public void onFile(String blob, byte[] content)
                                throws InterruptedException, GitHistoryException {
                            requireFewSightings();
                            waiting.acquire();
                            tasks.add(executor.submit(() -> {
                                try {
                                    analyse(blob, content, versions.get(blob), analysis);
                                } finally {
                                    waiting.release();
                                }
                            }));
                            progress.accept(++finished[0]);
                        }

                        @Override
                        public void onUnread(String blob, HistoryGap reason) {
                            unread.add(blob);
                            gaps.merge(reason, 1, Integer::sum);
                            progress.accept(++finished[0]);
                        }
                    });
            for (Future<?> task : tasks) {
                task.get();
            }
            requireFewSightings();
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
        String name = GitText.decodeFully(path);
        return FileTypes.extensionOf(name.substring(name.lastIndexOf('/') + 1));
    }

    private static void analyse(String blob, byte[] content, Set<String> extensions,
            BiConsumer<FileVersion, SourceText> analysis) {
        if (BinaryContentRule.isBinary(content)) {
            return;
        }
        for (String extension : extensions) {
            // The real path is not needed, and one version can have several.
            String name = "version." + extension;
            analysis.accept(new FileVersion(blob, extension), SourceReader.decode(
                    new SourceFile(Path.of(name), name, extension, content.length), content));
        }
    }

    private void addDetected(FileVersion version, SourceText source,
            Map<FileVersion, List<Sighting>> sightings) {
        List<Sighting> found = analyzer.analyze(source).exposures().stream()
                .map(exposure -> new Sighting(share(exposure.fingerprint()), exposure.type(),
                        exposure.maskedPreview(), exposure.lineNumber(), false)).toList();
        if (!found.isEmpty()) {
            sightingCount.addAndGet(found.size());
            sightings.put(version, found);
        }
    }

    private void addKnown(FileVersion version, SourceText source,
            Map<String, KnownCredential> known, Map<FileVersion, List<Sighting>> sightings) {
        List<Sighting> all = new ArrayList<>(sightings.getOrDefault(version, List.of()));
        Set<Place> detected = new HashSet<>();
        all.forEach(sighting -> detected.add(
                new Place(sighting.fingerprint(), sighting.lineNumber())));
        analyzer.findKnown(source, known.keySet()).forEach((fingerprint, lines) -> {
            KnownCredential credential = known.get(fingerprint);
            for (int line : lines) {
                if (!detected.contains(new Place(fingerprint, line))) {
                    sightingCount.incrementAndGet();
                    all.add(new Sighting(share(fingerprint), credential.type(),
                            credential.maskedPreview(), line, true));
                }
            }
        });
        if (!all.isEmpty()) {
            all.sort(Comparator.comparingInt(Sighting::lineNumber));
            sightings.put(version, all);
        }
    }

    private String share(String fingerprint) {
        String existing = fingerprints.putIfAbsent(fingerprint, fingerprint);
        return existing == null ? fingerprint : existing;
    }

    private void requireFewSightings() throws GitHistoryException {
        if (sightingCount.get() > MAXIMUM_SIGHTINGS) {
            throw TimelineBuilder.tooLarge();
        }
    }
}
