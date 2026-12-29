package com.leaklens.model;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Everything discovery learned about a project folder.
 *
 * @param rootDirectory folder that was searched
 * @param files         files that may be scanned
 * @param skipped       files and folders left out, so gaps in coverage are visible
 */
public record DiscoveryResult(Path rootDirectory, List<SourceFile> files, List<SkippedPath> skipped) {

    public DiscoveryResult {
        // Copies cannot be changed later by whoever supplied the lists.
        files = List.copyOf(files);
        skipped = List.copyOf(skipped);
    }

    public long totalBytes() {
        return files.stream().mapToLong(SourceFile::sizeBytes).sum();
    }

    /** File counts by extension. A TreeMap keeps the extensions in alphabetical order. */
    public Map<String, Integer> countByExtension() {
        Map<String, Integer> counts = new TreeMap<>();
        for (SourceFile file : files) {
            counts.merge(file.extension(), 1, Integer::sum);
        }
        return counts;
    }

    /** Skip counts by reason. A HashMap is enough because only lookups are needed. */
    public Map<SkipReason, Integer> countBySkipReason() {
        Map<SkipReason, Integer> counts = new HashMap<>();
        for (SkippedPath path : skipped) {
            counts.merge(path.reason(), 1, Integer::sum);
        }
        return counts;
    }
}
