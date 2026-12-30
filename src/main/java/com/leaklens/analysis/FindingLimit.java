package com.leaklens.analysis;

import java.util.List;

/**
 * Limits how many findings one scan lists. A single file of 5 MB can have more than 100,000, and
 * nobody could use such a report. Whoever leaves findings out has to say so.
 */
public final class FindingLimit {

    public static final int PER_FILE = 2_000;
    private static final int PER_SCAN = 100_000;

    private int left = PER_SCAN;

    /** Returns the first findings of the next file. It has fewer than the file if some are left out. */
    public List<Exposure> apply(List<Exposure> exposures) {
        List<Exposure> kept = first(exposures, Math.min(PER_FILE, left));
        left -= kept.size();
        return kept;
    }

    private static List<Exposure> first(List<Exposure> exposures, int number) {
        // A copy, because a part of a list would keep all of it in memory.
        return exposures.size() <= number ? exposures : List.copyOf(exposures.subList(0, number));
    }
}
