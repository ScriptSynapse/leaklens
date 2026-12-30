package com.leaklens.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.leaklens.analysis.ContextAnalyzer;
import com.leaklens.analysis.ContextAssessment;
import com.leaklens.analysis.ExposureContext;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.RiskCalculator;
import com.leaklens.detection.Candidate;
import com.leaklens.detection.CredentialMask;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.CredentialType;
import com.leaklens.model.DiscoveryResult;
import com.leaklens.model.Finding;
import com.leaklens.model.Project;
import com.leaklens.model.ScanResult;
import com.leaklens.model.SkipReason;
import com.leaklens.model.SkippedPath;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.FileDiscoveryEngine;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.scanner.SourceReader;
import com.leaklens.scanner.SourceText;

/** Runs a complete scan: find files, detect candidates, judge their context and score them. */
public class ScanService {

    /** A few threads speed up scanning while leaving the computer responsive. */
    private static final int MAXIMUM_THREADS = 4;

    private final FileDiscoveryEngine discoveryEngine;
    private final SourceReader reader;
    private final DetectionEngine detectionEngine;
    private final Fingerprinter fingerprinter;
    private final ContextAnalyzer contextAnalyzer = new ContextAnalyzer();
    private final RiskCalculator riskCalculator = new RiskCalculator();

    public ScanService(ScanOptions options, DetectionEngine detectionEngine,
            Fingerprinter fingerprinter) {
        this.discoveryEngine = new FileDiscoveryEngine(options);
        this.reader = new SourceReader(options.maxFileSizeBytes());
        this.detectionEngine = detectionEngine;
        this.fingerprinter = fingerprinter;
    }

    /** Scans a folder. Interrupting the current thread cancels the scan. */
    public ScanResult scan(Path directory, ScanListener listener)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException {
        Instant startedAt = Instant.now();
        DiscoveryResult discovery = discoveryEngine.discover(directory,
                (filesExamined, path) -> listener.onDiscovery(filesExamined));
        List<FileAnalysis> analyses = analyseAll(discovery.files(), listener);

        Path root = discovery.rootDirectory();
        List<Finding> findings = createFindings(analyses, Files.exists(root.resolve(".git")));
        return new ScanResult(Project.fromDirectory(root), startedAt, Instant.now(),
                withUnreadableFiles(discovery, analyses), findings,
                analyses.stream().mapToInt(FileAnalysis::ignored).sum());
    }

    private List<FileAnalysis> analyseAll(List<SourceFile> files, ScanListener listener)
            throws ScanCancelledException, ScanFailedException {
        int threads = Math.min(MAXIMUM_THREADS, Runtime.getRuntime().availableProcessors());
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<FileAnalysis>> pending = new ArrayList<>();
            for (SourceFile file : files) {
                pending.add(executor.submit(() -> analyse(file)));
            }
            // Results are collected in file order, so every scan reports them the same way.
            List<FileAnalysis> analyses = new ArrayList<>();
            int findings = 0;
            for (Future<FileAnalysis> future : pending) {
                // get() does not notice an interruption when its result is already available.
                if (Thread.currentThread().isInterrupted()) {
                    throw new ScanCancelledException();
                }
                FileAnalysis analysis = future.get();
                analyses.add(analysis);
                findings += analysis.exposures().size();
                listener.onAnalysis(analyses.size(), files.size(), findings);
            }
            return analyses;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // Lets the caller see the interruption too.
            throw new ScanCancelledException();
        } catch (ExecutionException e) {
            throw new ScanFailedException("A file could not be analysed.", e.getCause());
        } finally {
            executor.shutdownNow();
        }
    }

    /** Runs on a worker thread. Raw values are replaced by fingerprints before it returns. */
    private FileAnalysis analyse(SourceFile file) {
        SourceText source;
        try {
            source = reader.read(file);
        } catch (IOException e) {
            return new FileAnalysis(file, false, List.of(), 0);
        }
        List<Exposure> exposures = new ArrayList<>();
        int ignored = 0;
        for (Candidate candidate : detectionEngine.detect(source)) {
            Optional<ContextAssessment> context = contextAnalyzer.analyze(candidate, source);
            if (context.isPresent()) {
                exposures.add(new Exposure(candidate.type(), file.relativePath(),
                        source.lineNumberAt(candidate.start()), context.get(),
                        CredentialMask.preview(candidate),
                        fingerprinter.fingerprint(candidate.value())));
            } else {
                ignored++;
            }
        }
        return new FileAnalysis(file, true, exposures, ignored);
    }

    private List<Finding> createFindings(List<FileAnalysis> analyses, boolean versionControlled) {
        List<Exposure> exposures = analyses.stream()
                .flatMap(analysis -> analysis.exposures().stream())
                .toList();
        // Equal fingerprints mean the same secret, so counting them finds repeated secrets.
        Map<String, Integer> occurrences = new HashMap<>();
        for (Exposure exposure : exposures) {
            occurrences.merge(exposure.fingerprint(), 1, Integer::sum);
        }
        return exposures.stream()
                .map(exposure -> new Finding(exposure.type(), exposure.relativePath(),
                        exposure.lineNumber(), exposure.context().confidence(),
                        exposure.maskedPreview(),
                        riskCalculator.assess(exposure.type(), exposure.context(),
                                new ExposureContext(occurrences.get(exposure.fingerprint()),
                                        versionControlled)),
                        exposure.fingerprint()))
                .sorted(Comparator.comparingInt(Finding::getRiskScore).reversed()
                        .thenComparing(Finding::getRelativePath)
                        .thenComparingInt(Finding::getLineNumber))
                .toList();
    }

    /** Moves files that could not be opened from the scanned list to the skipped list. */
    private static DiscoveryResult withUnreadableFiles(DiscoveryResult discovery,
            List<FileAnalysis> analyses) {
        List<SourceFile> scanned = new ArrayList<>();
        List<SkippedPath> skipped = new ArrayList<>(discovery.skipped());
        for (FileAnalysis analysis : analyses) {
            if (analysis.readable()) {
                scanned.add(analysis.file());
            } else {
                skipped.add(new SkippedPath(analysis.file().relativePath(), SkipReason.UNREADABLE));
            }
        }
        return new DiscoveryResult(discovery.rootDirectory(), scanned, skipped);
    }

    /** A likely credential, already reduced to its preview and fingerprint. */
    private record Exposure(CredentialType type, String relativePath, int lineNumber,
            ContextAssessment context, String maskedPreview, String fingerprint) {
    }

    private record FileAnalysis(SourceFile file, boolean readable, List<Exposure> exposures,
            int ignored) {
    }
}
