package com.leaklens.model;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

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

    /** Whether everything the other scope included is included here too. */
    public boolean covers(InvestigationScope other) {
        return extensions.containsAll(other.extensions)
                && other.excludedDirectories.containsAll(excludedDirectories)
                && maxFileSizeBytes >= other.maxFileSizeBytes;
    }
}
