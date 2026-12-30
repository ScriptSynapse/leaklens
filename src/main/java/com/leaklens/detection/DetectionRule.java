package com.leaklens.detection;

import java.util.List;
import java.util.Objects;

import com.leaklens.scanner.SourceText;

/**
 * Base class for everything that can recognise potential credentials.
 *
 * <p>To support a new kind of secret, extend this class and add the rule to
 * {@link DetectionEngine}. Rules are shared between threads, so they must not store anything
 * about the file being searched.
 */
public abstract class DetectionRule {

    private final String id;
    private final int baseConfidence;

    protected DetectionRule(String id, int baseConfidence) {
        this.id = Objects.requireNonNull(id, "id");
        if (baseConfidence < 0 || baseConfidence > 100) {
            throw new IllegalArgumentException("Confidence must be from 0 to 100 in rule " + id);
        }
        this.baseConfidence = baseConfidence;
    }

    public final String id() {
        return id;
    }

    /** Says in a few words what the rule finds. */
    public abstract String description();

    /** Confidence that a match is a credential, before its context is considered. */
    protected final int baseConfidence() {
        return baseConfidence;
    }

    /** Returns every match in the text. A match is only a suspicion, not a confirmed secret. */
    public abstract List<Candidate> detect(SourceText source);
}
