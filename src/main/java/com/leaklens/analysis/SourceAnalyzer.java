package com.leaklens.analysis;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.leaklens.detection.Candidate;
import com.leaklens.detection.CredentialMask;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.model.Finding;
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

    private final DetectionEngine engine;
    private final Fingerprinter fingerprinter;
    private final ContextAnalyzer contextAnalyzer = new ContextAnalyzer();

    public SourceAnalyzer(DetectionEngine engine, Fingerprinter fingerprinter) {
        this.engine = engine;
        this.fingerprinter = fingerprinter;
    }

    /** Can be called by several threads at once. */
    public Analysis analyze(SourceText source) {
        List<Exposure> exposures = new ArrayList<>();
        int ignored = 0;
        for (Candidate candidate : engine.detect(source)) {
            Optional<ContextAssessment> context = contextAnalyzer.analyze(candidate, source);
            if (context.isPresent()) {
                exposures.add(new Exposure(candidate.type(), source.file().relativePath(),
                        source.lineNumberAt(candidate.start()), context.get(),
                        CredentialMask.preview(candidate),
                        fingerprinter.fingerprint(candidate.value())));
            } else {
                ignored++;
            }
        }
        return new Analysis(exposures, ignored);
    }

    /**
     * Hides values with a known credential format in a short text, such as the name of a branch.
     * An ordinary password cannot be told apart from other words there.
     */
    public String hideCredentials(String text) {
        SourceFile file = new SourceFile(Path.of("name.txt"), "name.txt", "txt", text.length());
        StringBuilder result = new StringBuilder(text);
        // From the end to the start, so that earlier positions stay correct.
        for (Candidate candidate : engine.detect(new SourceText(file, text)).reversed()) {
            if (candidate.knownFormat()) {
                result.replace(candidate.start(), candidate.end(), Finding.MASK);
            }
        }
        return result.toString();
    }
}
