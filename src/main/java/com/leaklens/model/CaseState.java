package com.leaklens.model;

/** How far the work on an exposed credential is, in order. */
public enum CaseState {

    DETECTED("Detected", "Find out what the credential gives access to, and who uses it."),
    INVESTIGATING("Investigating",
            "Replace the credential at the service it belongs to, or ask its owner to do that."),
    ROTATION_REQUESTED("Rotation requested",
            "When the old value no longer works, state that the credential was rotated."),
    ROTATION_ATTESTED("Rotation stated by you",
            "Remove the old value from the code, then investigate again to verify it."),
    CURRENT_ABSENCE_VERIFIED("Current-code absence verified",
            "The Git history could not be checked completely. See the latest check for the reason."),
    HISTORY_CLEANUP_REQUIRED("Historical cleanup required",
            "Old commits still contain the value. Clean the history yourself and investigate "
                    + "again, or close the case and explain why it can stay."),
    HISTORY_CLEANUP_VERIFIED("Historical cleanup verified",
            "Nothing is left in this copy of the repository. You can close the case."),
    CLOSED("Closed", "Nothing more to do, unless a later investigation finds the value again.");

    private final String displayName;
    private final String nextStep;

    CaseState(String displayName, String nextStep) {
        this.displayName = displayName;
        this.nextStep = nextStep;
    }

    public String displayName() {
        return displayName;
    }

    /** Tells the user what to do now. */
    public String nextStep() {
        return nextStep;
    }
}
