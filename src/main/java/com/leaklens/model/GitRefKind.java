package com.leaklens.model;

/** Kinds of name that keep a commit reachable. */
public enum GitRefKind {

    BRANCH("Branch"),
    REMOTE_BRANCH("Remote branch"),
    TAG("Tag"),
    /** The current commit, if no branch is checked out. */
    DETACHED_HEAD("Current commit"),
    /** Anything else Git keeps, such as a stash. */
    OTHER("Other reference");

    private final String displayName;

    GitRefKind(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
