package com.leaklens.scanner;

import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;

import com.leaklens.model.SkipReason;
import com.leaklens.util.FileTypes;

/** Accepts only the file types selected in the scan options. */
class SupportedTypeRule implements FileRule {

    private final ScanOptions options;

    SupportedTypeRule(ScanOptions options) {
        this.options = options;
    }

    @Override
    public Optional<SkipReason> check(Path file, BasicFileAttributes attributes) {
        return options.includesExtension(FileTypes.extensionOf(file))
                ? Optional.empty()
                : Optional.of(SkipReason.UNSUPPORTED_TYPE);
    }
}
