package com.leaklens.git;

import java.time.Duration;

/**
 * How much of a repository is read. Real projects stay far below these limits, which stop a
 * hostile or enormous one from filling the memory or running for hours.
 *
 * @param commits   newest commits to read
 * @param changes   relevant file changes in all those commits
 * @param totalBytes contents of old file versions to read
 * @param time      for reading the history
 */
public record HistoryLimits(int commits, int changes, long totalBytes, Duration time) {

    public static HistoryLimits defaults() {
        return new HistoryLimits(200_000, 2_000_000, 4L * 1024 * 1024 * 1024,
                Duration.ofMinutes(30));
    }
}
