package com.leaklens.model;

/** What a commit did to a credential in one file, compared with the commit before it. */
public enum ExposureEventKind {

    INTRODUCED("Introduced"),
    /** The oldest commit that is available already had it, so it may be older. */
    ALREADY_PRESENT("Already present"),
    COPIED("Added to another file"),
    MOVED("Moved from another file"),
    CHANGED("File changed, credential still present"),
    REMOVED("Removed"),
    REINTRODUCED("Returned after removal"),
    MERGED("Arrived through a merge"),
    MERGED_REMOVAL("Removed through a merge"),
    UNCHECKED("File version could not be checked");

    private final String displayName;

    ExposureEventKind(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
