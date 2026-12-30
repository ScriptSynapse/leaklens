package com.leaklens.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.leaklens.analysis.Fingerprinter;
import com.leaklens.detection.Candidate;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.SecretInNoteException;
import com.leaklens.model.SourceFile;
import com.leaklens.scanner.SourceText;

/**
 * Keeps credentials out of notes, which are the only text a user can add to the database.
 *
 * <p>It recognises every secret that was found in the project, by comparing fingerprints, and
 * values with a known credential format. Any other password looks like an ordinary word.
 */
class NoteGuard {

    /** The most parts a secret is expected to have. "maple-Tram!" has four: maple, -, Tram, !. */
    private static final int MAXIMUM_PARTS = 40;

    private final DetectionEngine engine;
    private final Fingerprinter fingerprinter;

    NoteGuard(DetectionEngine engine, Fingerprinter fingerprinter) {
        this.engine = engine;
        this.fingerprinter = fingerprinter;
    }

    /** @param known the fingerprints of the secrets that were found in the project */
    void check(String note, Set<String> known) throws SecretInNoteException {
        if (containsKnownFormat(note) || containsOneOf(note, known)) {
            throw new SecretInNoteException();
        }
    }

    private boolean containsKnownFormat(String note) {
        SourceFile file = new SourceFile(Path.of("note.txt"), "note.txt", "txt", note.length());
        return engine.detect(new SourceText(file, note)).stream().anyMatch(Candidate::knownFormat);
    }

    /**
     * It is unknown where a secret starts and ends, because it can be quoted, follow an equals
     * sign, or contain spaces and punctuation itself. Every stretch of text is therefore tried
     * that starts and ends at the edge of a word or symbol.
     */
    private boolean containsOneOf(String note, Set<String> known) {
        List<Integer> edges = findEdges(note);
        for (int start = 0; start < edges.size(); start++) {
            int last = Math.min(edges.size() - 1, start + MAXIMUM_PARTS);
            for (int end = start + 1; end <= last; end++) {
                String text = note.substring(edges.get(start), edges.get(end));
                if (known.contains(fingerprinter.fingerprint(text))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Positions at the start, at the end, and on both sides of every space and symbol. */
    private static List<Integer> findEdges(String note) {
        List<Integer> edges = new ArrayList<>();
        for (int i = 0; i <= note.length(); i++) {
            if (i == 0 || i == note.length() || !Character.isLetterOrDigit(note.charAt(i))
                    || !Character.isLetterOrDigit(note.charAt(i - 1))) {
                edges.add(i);
            }
        }
        return edges;
    }
}
