package com.leaklens.git;

import java.util.List;

/**
 * One file that the next commit would add or change.
 *
 * @param path     exact name of the file. Each character stands for one byte, as in
 *                 {@link FileChange}
 * @param kind     what is staged under this name
 * @param blob     hash of the staged contents, or empty if the file has none of its own
 * @param previous versions of the same file in the commits that the next one follows
 */
public record StagedFile(String path, Kind kind, String blob, List<Version> previous) {

    /** What is staged. */
    public enum Kind { FILE, LINK, SUBMODULE, CONFLICT }

    /** An earlier version. Its name is different if the file was renamed since then. */
    public record Version(String path, String blob) {
    }

    public StagedFile {
        previous = List.copyOf(previous);
    }
}
