package com.leaklens.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * How much of a project a scan really examined.
 *
 * @param filesExamined files that were searched for credentials
 * @param notExamined   files and folders that should have been searched but could not be
 * @param leftOut       everything that was not searched, by reason, including those on purpose
 */
public record Coverage(int filesExamined, List<SkippedPath> notExamined,
        Map<SkipReason, Integer> leftOut) {

    public Coverage {
        notExamined = List.copyOf(notExamined);
        // An EnumMap always lists the reasons in the same order.
        Map<SkipReason, Integer> ordered = new EnumMap<>(SkipReason.class);
        ordered.putAll(leftOut);
        leftOut = Collections.unmodifiableMap(ordered);
    }

    public static Coverage of(DiscoveryResult discovery) {
        return new Coverage(discovery.files().size(), discovery.skipped().stream()
                .filter(path -> path.reason().leavesGap()).toList(), discovery.countBySkipReason());
    }

    /** Whether the absence of findings means something. */
    public boolean isComplete() {
        return filesExamined > 0 && notExamined.isEmpty();
    }
}
