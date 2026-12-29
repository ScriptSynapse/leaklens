package com.leaklens.model;

/** Stages in handling a finding. */
public enum FindingStatus {

    OPEN("Open", true),
    UNDER_REVIEW("Under Review", true),
    RESOLVED("Resolved", false),
    ACCEPTED_RISK("Accepted Risk", false),
    FALSE_POSITIVE("False Positive", false);

    private final String displayName;
    private final boolean needsAction;

    FindingStatus(String displayName, boolean needsAction) {
        this.displayName = displayName;
        this.needsAction = needsAction;
    }

    public String displayName() {
        return displayName;
    }

    /** Whether someone still has to deal with a finding in this status. */
    public boolean needsAction() {
        return needsAction;
    }
}
