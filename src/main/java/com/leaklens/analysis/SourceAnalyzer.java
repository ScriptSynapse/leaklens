package com.leaklens.analysis;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.leaklens.detection.Candidate;
import com.leaklens.detection.CredentialMask;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingPlace;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.SourceText;

/**
 * Finds the likely credentials in one text.
 *
 * <p>Files on disk and old versions from Git go through the same code, so the same secret always
 * gets the same fingerprint. Raw values never leave this class.
 */
public class SourceAnalyzer {

    /**
     * What one text contains.
     *
     * @param exposures likely credentials, in the order they appear
     * @param ignored   number of matches that were dismissed as harmless
     */
    public record Analysis(List<Exposure> exposures, int ignored) {
    }

    /** Shorter values, such as "test", are often equal by chance. */
    private static final int SHORTEST_COMPARED = 6;

    private final DetectionEngine engine;
    private final Fingerprinter fingerprinter;
    private final ContextAnalyzer contextAnalyzer = new ContextAnalyzer();

    public SourceAnalyzer(DetectionEngine engine, Fingerprinter fingerprinter) {
        this.engine = engine;
        this.fingerprinter = fingerprinter;
    }

    /** Identifies the rules of the project that are used. */
    public String rules() {
        return engine.identity();
    }

    /** Can be called by several threads at once. */
    public Analysis analyze(SourceText source) {
        List<Exposure> exposures = new ArrayList<>();
        int ignored = 0;
        Map<List<String>, Integer> alike = new HashMap<>();
        ConnectionWords connections = new ConnectionWords(source.content());
        for (Candidate candidate : engine.detect(source)) {
            Optional<ContextAssessment> context = contextAnalyzer.analyze(candidate, source,
                    connections);
            if (context.isPresent()) {
                int number = alike.merge(List.of(candidate.ruleId(), candidate.place()), 1,
                        Integer::sum);
                exposures.add(new Exposure(candidate.type(), source.file().relativePath(),
                        source.lineNumberAt(candidate.start()), context.get(),
                        CredentialMask.preview(candidate),
                        fingerprinter.fingerprint(candidate.value()),
                        FindingPlace.of(candidate.ruleId(), source.file().relativePath(),
                                candidate.place(), number, source.columnAt(candidate.start()))));
            } else {
                ignored++;
            }
        }
        return new Analysis(exposures, ignored);
    }

    /**
     * Finds known credentials by comparing fingerprints, whatever name they have. Detection
     * relies on names, so it misses a password that is assigned to, for example, "label".
     *
     * @param known fingerprints to look for
     * @return the lines of each one that was found
     */
    public Map<String, Set<Integer>> findKnown(SourceText source, Set<String> known) {
        Map<String, Set<Integer>> lines = new TreeMap<>();
        engine.visitValues(source, (value, position) -> {
            if (value.length() < SHORTEST_COMPARED) {
                return;
            }
            String fingerprint = fingerprinter.fingerprint(value);
            if (known.contains(fingerprint)) {
                lines.computeIfAbsent(fingerprint, key -> new TreeSet<>())
                        .add(source.lineNumberAt(position));
            }
        });
        return lines;
    }

    /**
     * Hides values with a known credential format in a short text, such as the name of a branch.
     * An ordinary password cannot be told apart from other words there.
     */
    public String hideCredentials(String text) {
        SourceFile file = new SourceFile(Path.of("name.txt"), "name.txt", "txt", text.length());
        StringBuilder result = new StringBuilder(text);
        List<int[]> ranges = new ArrayList<>();
        for (Candidate candidate : engine.detect(new SourceText(file, text))) {
            if (!candidate.knownFormat()) {
                continue;
            }
            if (!ranges.isEmpty() && candidate.start() < ranges.getLast()[1]) {
                ranges.getLast()[1] = Math.max(ranges.getLast()[1], candidate.end());
            } else {
                ranges.add(new int[] {candidate.start(), candidate.end()});
            }
        }
        // From the end to the start, so that earlier positions stay correct.
        ranges.reversed().forEach(range -> result.replace(range[0], range[1], Finding.MASK));
        return result.toString();
    }
}
