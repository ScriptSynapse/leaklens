package com.leaklens.detection;

import java.util.List;

import com.leaklens.scanner.SourceText;

/**
 * Base class for rules that look at named values, such as {@code password = "..."}.
 *
 * <p>Finding the named values is the slowest part of a scan. {@link DetectionEngine} does it
 * once for each file and gives the result to every rule of this kind.
 */
abstract class AssignmentRule extends DetectionRule {

    protected AssignmentRule(String id, int baseConfidence) {
        super(id, baseConfidence);
    }

    @Override
    public final List<Candidate> detect(SourceText source) {
        return examine(source, new AssignmentParser().parse(source));
    }

    /** Returns every match, given the named values that were found in the text. */
    protected abstract List<Candidate> examine(SourceText source, List<Assignment> assignments);
}
