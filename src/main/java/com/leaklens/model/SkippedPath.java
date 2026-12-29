package com.leaklens.model;

/**
 * A file or folder that will not be scanned.
 *
 * @param relativePath location inside the project with "/" separators
 * @param reason       why it was skipped
 */
public record SkippedPath(String relativePath, SkipReason reason) {
}
