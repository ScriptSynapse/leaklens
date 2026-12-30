package com.leaklens.model;

import java.util.Set;
import java.util.TreeSet;
import java.util.Collections;

/**
 * Which files an investigation looked at.
 *
 * @param extensions          file types that were included
 * @param excludedDirectories folder names that were skipped
 * @param maxFileSizeBytes    largest file that was read
 */
public record InvestigationScope(Set<String> extensions, Set<String> excludedDirectories,
        long maxFileSizeBytes) {

    public InvestigationScope {
        // Sorted, so the same scope is always saved as the same text.
        extensions = Collections.unmodifiableSet(new TreeSet<>(extensions));
        excludedDirectories = Collections.unmodifiableSet(new TreeSet<>(excludedDirectories));
    }
}
