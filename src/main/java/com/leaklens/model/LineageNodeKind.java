package com.leaklens.model;

/** What a node in a lineage graph stands for. */
public enum LineageNodeKind {

    COMMIT("Commits"),
    FILE("Files"),
    CREDENTIAL("Credential"),
    REF("Branches and tags");

    private final String title;

    LineageNodeKind(String title) {
        this.title = title;
    }

    /** Heading for a group of these nodes. */
    public String title() {
        return title;
    }
}
