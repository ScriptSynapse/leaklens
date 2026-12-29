package com.leaklens.analysis;

/**
 * How widely a credential may have spread.
 *
 * @param occurrences       places in the project where the same value was found
 * @param versionControlled whether the project folder is a Git repository
 */
public record ExposureContext(int occurrences, boolean versionControlled) {
}
