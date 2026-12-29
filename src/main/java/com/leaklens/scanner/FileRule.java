package com.leaklens.scanner;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;

import com.leaklens.model.SkipReason;

/** One test that a file must pass before it can be scanned. */
@FunctionalInterface
public interface FileRule {

    /**
     * Returns the reason to skip the file, or an empty result if the file passes.
     *
     * @throws IOException if the file has to be read and cannot be
     */
    Optional<SkipReason> check(Path file, BasicFileAttributes attributes) throws IOException;
}
