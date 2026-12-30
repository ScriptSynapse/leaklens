package com.leaklens.model;

/** Why discovery left out a file or folder. */
public enum SkipReason {

    EXCLUDED_DIRECTORY("Excluded folder", false),
    EXCLUDED_PATH("Excluded by a pattern", false),
    UNSUPPORTED_TYPE("Unsupported file type", false),
    TOO_LARGE("Larger than the size limit", true),
    BINARY_CONTENT("Binary content", false),
    LINK("Link to another location", false),
    NOT_REGULAR_FILE("Not a regular file", false),
    UNREADABLE("Could not be read", true),
    CONFLICT("Has a merge conflict", true),
    TOO_MANY_FINDINGS("Too many findings to list all", true);

    private final String displayName;
    private final boolean leavesGap;

    SkipReason(String displayName, boolean leavesGap) {
        this.displayName = displayName;
        this.leavesGap = leavesGap;
    }

    public String displayName() {
        return displayName;
    }

    /** Whether this leaves out something that should have been scanned. */
    public boolean leavesGap() {
        return leavesGap;
    }
}
