package com.leaklens.model;

import java.nio.file.Path;

/**
 * A file that passed every discovery rule and may be scanned.
 *
 * @param path         absolute location, used to read the file
 * @param relativePath location inside the project with "/" separators, used for display
 * @param extension    lower-case file type without the dot
 * @param sizeBytes    size when the file was discovered
 */
public record SourceFile(Path path, String relativePath, String extension, long sizeBytes) {
}
