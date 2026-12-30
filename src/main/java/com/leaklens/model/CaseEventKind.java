package com.leaklens.model;

/** Steps in the history of a case. */
public enum CaseEventKind {

    OPENED("Detected"),
    CHECKED("Checked"),
    INVESTIGATING("Investigation started"),
    ROTATION_REQUESTED("Rotation requested"),
    /** Only the user can know this. LEAKLENS never contacts the service behind a credential. */
    ROTATION_ATTESTED("Rotation stated by you"),
    ROTATION_WITHDRAWN("Rotation statement withdrawn"),
    NOTE("Note"),
    CLOSED("Closed"),
    DISMISSED("Dismissed: not a real credential"),
    REOPENED("Reopened");

    private final String displayName;

    CaseEventKind(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
