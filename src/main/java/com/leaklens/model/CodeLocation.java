package com.leaklens.model;

/**
 * A line in a current file.
 *
 * @param relativePath the file
 * @param lineNumber   the line, starting at 1
 */
public record CodeLocation(String relativePath, int lineNumber) {
}
