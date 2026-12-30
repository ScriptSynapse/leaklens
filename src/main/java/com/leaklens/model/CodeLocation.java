package com.leaklens.model;

/**
 * A line in a current file.
 *
 * @param relativePath the file
 * @param lineNumber   the line, starting at 1
 * @param byValue      whether only its value gave it away, because its name looks harmless
 */
public record CodeLocation(String relativePath, int lineNumber, boolean byValue) {
}
