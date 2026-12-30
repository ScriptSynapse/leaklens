package com.leaklens.model;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What was found in the current files and Git history of a project, and how much was examined.
 *
 * @param project     the project
 * @param startedAt   when the investigation began
 * @param finishedAt  when it ended
 * @param scope       settings it used. A later result is only comparable with the same ones
 * @param headBranch  branch that was checked out, or empty
 * @param commits     number of commits examined
 * @param versions    number of different file versions examined
 * @param gaps        what could not be examined, and how often
 * @param timelines   one for each credential
 */
public record Investigation(Project project, Instant startedAt, Instant finishedAt,
        InvestigationScope scope, String headBranch, int commits, int versions,
        Map<HistoryGap, Integer> gaps, List<ExposureTimeline> timelines) {

    public Investigation {
        // An EnumMap keeps the order, so the reasons are always listed the same way.
        Map<HistoryGap, Integer> sorted = new EnumMap<>(HistoryGap.class);
        sorted.putAll(gaps);
        gaps = Collections.unmodifiableMap(sorted);
        timelines = List.copyOf(timelines);
    }

    /** Only a complete investigation can show that a credential is absent. */
    public boolean complete() {
        return gaps.isEmpty();
    }
}
