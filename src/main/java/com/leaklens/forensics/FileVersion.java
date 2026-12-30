package com.leaklens.forensics;

/**
 * One version of a file, together with its type. Detection treats the same contents differently
 * in, for example, a YAML and a Java file.
 */
record FileVersion(String blob, String extension) {
}
