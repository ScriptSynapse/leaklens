package com.leaklens.scanner;

import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;

import com.leaklens.model.SkipReason;

/** Rejects files that are too large to scan safely. */
class FileSizeRule implements FileRule {

    private final long maximumBytes;

    FileSizeRule(long maximumBytes) {
        this.maximumBytes = maximumBytes;
    }

    @Override
    public Optional<SkipReason> check(Path file, BasicFileAttributes attributes) {
        return attributes.size() <= maximumBytes
                ? Optional.empty()
                : Optional.of(SkipReason.TOO_LARGE);
    }
}
