package com.leaklens.model;

/**
 * One step in the history of a credential. The commit and blob hash together identify the
 * evidence, so anyone with the repository can check it.
 *
 * @param kind         what happened
 * @param commit       commit in which it happened
 * @param relativePath file it happened in
 * @param previousPath where a moved credential came from, or empty
 * @param lineNumber   first line with the credential, or 0 if the file no longer has it
 * @param occurrences  how often the file has it
 * @param byValue      whether only its value gave it away, because its name looks harmless
 * @param blob         hash of this version of the file, or empty if the file was removed
 */
public record ExposureEvent(ExposureEventKind kind, GitCommit commit, String relativePath,
        String previousPath, int lineNumber, int occurrences, boolean byValue, String blob) {
}
