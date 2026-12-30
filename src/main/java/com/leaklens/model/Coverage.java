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
 * @param staged        whether only the staged changes of a commit were checked. It is normal that
 *                      none of them has to be searched
 */
public record Coverage(int filesExamined, List<SkippedPath> notExamined,
        Map<SkipReason, Integer> leftOut, boolean staged) {

    public Coverage {
        notExamined = List.copyOf(notExamined);
        // An EnumMap always lists the reasons in the same order.
        Map<SkipReason, Integer> ordered = new EnumMap<>(SkipReason.class);
        ordered.putAll(leftOut);
        leftOut = Collections.unmodifiableMap(ordered);
    }

    /** For all files of a project, so there should be at least one. */
    public static Coverage of(DiscoveryResult discovery) {
        return new Coverage(discovery.files().size(), gaps(discovery.skipped()),
                discovery.countBySkipReason(), false);
    }

    /** For the changes that are staged for the next commit. */
    public static Coverage ofStaged(int filesExamined, List<SkippedPath> skipped) {
        Map<SkipReason, Integer> counts = new EnumMap<>(SkipReason.class);
        skipped.forEach(path -> counts.merge(path.reason(), 1, Integer::sum));
        return new Coverage(filesExamined, gaps(skipped), counts, true);
    }

    private static List<SkippedPath> gaps(List<SkippedPath> skipped) {
        return skipped.stream().filter(path -> path.reason().leavesGap()).toList();
    }

    /** Whether the absence of findings means something. */
    public boolean isComplete() {
        return (filesExamined > 0 || staged) && notExamined.isEmpty();
    }
}
