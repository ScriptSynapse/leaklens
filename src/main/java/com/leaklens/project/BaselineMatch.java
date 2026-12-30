package com.leaklens.project;

import java.util.List;

import com.leaklens.model.Finding;

/**
 * What a check says about the findings in the baseline.
 *
 * @param existing   findings that are still there
 * @param resolved   entries whose file was examined or is gone, and whose finding is no longer there
 * @param notChecked entries that nobody looked for, because their file was left out or could not be
 *                   examined, or their rule does not exist any more. They may still be there
 */
public record BaselineMatch(List<Finding> existing, List<Baseline.Entry> resolved,
        List<Baseline.Entry> notChecked) {

    public static final BaselineMatch NONE = new BaselineMatch(List.of(), List.of(), List.of());

    public BaselineMatch {
        existing = List.copyOf(existing);
        resolved = List.copyOf(resolved);
        notChecked = List.copyOf(notChecked);
    }
}
