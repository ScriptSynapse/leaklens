package com.leaklens.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.leaklens.analysis.Exposure;
import com.leaklens.analysis.FindingBuilder;
import com.leaklens.analysis.FindingLimit;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.DiscoveryResult;
import com.leaklens.model.Finding;
import com.leaklens.model.Project;
import com.leaklens.model.ScanResult;
import com.leaklens.model.SkipReason;
import com.leaklens.model.SkippedPath;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.FileDiscoveryEngine;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.scanner.SourceReader;

/** Runs a complete scan: find files, detect candidates, judge their context and score them. */
public class ScanService {

    /** A few threads speed up scanning while leaving the computer responsive. */
    private static final int MAXIMUM_THREADS = 4;

    private final FileDiscoveryEngine discoveryEngine;
    private final SourceReader reader;
    private final SourceAnalyzer analyzer;
    private final FindingBuilder findingBuilder = new FindingBuilder();

    public ScanService(ScanOptions options, SourceAnalyzer analyzer) {
        this(options, PathExclusions.NONE, analyzer);
    }

    public ScanService(ScanOptions options, PathExclusions exclusions, SourceAnalyzer analyzer) {
        this.discoveryEngine = new FileDiscoveryEngine(options, exclusions);
        this.reader = new SourceReader(options.maxFileSizeBytes());
        this.analyzer = analyzer;
    }

    /** Scans a folder. Interrupting the current thread cancels the scan. */
    public ScanResult scan(Path directory, ScanListener listener)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException {
        return scan(directory, listener, Optional.empty());
    }

    /**
     * Scans a folder without searching the files again that are known to be clean. The result is
     * the same as without them.
     *
     * @param cleanFiles also remembers what this scan finds out
     */
    public ScanResult scan(Path directory, ScanListener listener, Optional<CleanFiles> cleanFiles)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException {
        Instant startedAt = Instant.now();
        DiscoveryResult discovery = discoveryEngine.discover(directory,
                (filesExamined, path) -> listener.onDiscovery(filesExamined));
        List<FileAnalysis> analyses = analyseAll(discovery.files(), listener, cleanFiles);

        Path root = discovery.rootDirectory();
        List<Finding> findings = findingBuilder.build(analyses.stream()
                .flatMap(analysis -> analysis.exposures().stream()).toList(),
                Files.exists(root.resolve(".git")));
        return new ScanResult(Project.fromDirectory(root), startedAt, Instant.now(),
                withGaps(discovery, analyses), findings,
                analyses.stream().mapToInt(FileAnalysis::ignored).sum());
    }

    private List<FileAnalysis> analyseAll(List<SourceFile> files, ScanListener listener,
            Optional<CleanFiles> cleanFiles)
            throws ScanCancelledException, ScanFailedException {
        int threads = Math.min(MAXIMUM_THREADS, Runtime.getRuntime().availableProcessors());
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<FileAnalysis>> pending = new ArrayList<>();
            for (SourceFile file : files) {
                pending.add(executor.submit(() -> analyse(file, cleanFiles)));
            }
            // Results are collected in file order, so every scan reports them the same way.
            List<FileAnalysis> analyses = new ArrayList<>();
            FindingLimit limit = new FindingLimit();
            int findings = 0;
            for (Future<FileAnalysis> future : pending) {
                // get() does not notice an interruption when its result is already available.
                if (Thread.currentThread().isInterrupted()) {
                    throw new ScanCancelledException();
                }
                FileAnalysis analysis = future.get().limitedBy(limit);
                analyses.add(analysis);
                findings += analysis.exposures().size();
                listener.onAnalysis(analyses.size(), files.size(), findings);
            }
            return analyses;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // Lets the caller see the interruption too.
            throw new ScanCancelledException();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof OutOfMemoryError) {
                throw new ScanFailedException("There is not enough memory for this project.",
                        "Leave out large files and folders, or use a smaller size limit.",
                        e.getCause());
            }
            throw new ScanFailedException("A file could not be analysed.", e.getCause());
        } finally {
            executor.shutdownNow();
        }
    }

    /** Runs on a worker thread. Raw values are replaced by fingerprints before it returns. */
    private FileAnalysis analyse(SourceFile file, Optional<CleanFiles> cleanFiles) {
        try {
            byte[] content = reader.readBytes(file);
            Optional<ByteBuffer> hash = cleanFiles.map(known ->
                    known.identify(analyzer.rules(), file.extension(), content));
            if (hash.isPresent() && cleanFiles.get().isClean(hash.get())) {
                return new FileAnalysis(file, Optional.empty(), List.of(), 0);
            }
            SourceAnalyzer.Analysis analysis = analyzer.analyze(SourceReader.decode(file, content));
            if (hash.isPresent() && analysis.exposures().isEmpty() && analysis.ignored() == 0) {
                cleanFiles.get().add(hash.get());
            }
            return new FileAnalysis(file, Optional.empty(), analysis.exposures(),
                    analysis.ignored()).limitedBy(new FindingLimit()); // Frees memory early.
        } catch (IOException e) {
            return new FileAnalysis(file, Optional.of(SkipReason.UNREADABLE), List.of(), 0);
        }
    }

    /** Moves files that were not examined completely from the scanned list to the skipped one. */
    private static DiscoveryResult withGaps(DiscoveryResult discovery,
            List<FileAnalysis> analyses) {
        List<SourceFile> scanned = new ArrayList<>();
        List<SkippedPath> skipped = new ArrayList<>(discovery.skipped());
        for (FileAnalysis analysis : analyses) {
            if (analysis.gap().isEmpty()) {
                scanned.add(analysis.file());
            } else {
                skipped.add(new SkippedPath(analysis.file().relativePath(), analysis.gap().get()));
            }
        }
        skipped.sort(Comparator.comparing(SkippedPath::relativePath));
        return new DiscoveryResult(discovery.rootDirectory(), scanned, skipped);
    }

    /** @param gap why the file was not examined completely, if it was not */
    private record FileAnalysis(SourceFile file, Optional<SkipReason> gap,
            List<Exposure> exposures, int ignored) {

        private FileAnalysis limitedBy(FindingLimit limit) {
            List<Exposure> kept = limit.apply(exposures);
            return kept.size() == exposures.size() ? this : new FileAnalysis(file,
                    Optional.of(SkipReason.TOO_MANY_FINDINGS), kept, ignored);
        }
    }
}
