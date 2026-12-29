package com.leaklens.model;

/** Why discovery left out a file or folder. */
public enum SkipReason {

    EXCLUDED_DIRECTORY("Excluded folder"),
    UNSUPPORTED_TYPE("Unsupported file type"),
    TOO_LARGE("Larger than the size limit"),
    BINARY_CONTENT("Binary content"),
    LINK("Link to another location"),
    NOT_REGULAR_FILE("Not a regular file"),
    UNREADABLE("Could not be read");

    private final String displayName;

    SkipReason(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
