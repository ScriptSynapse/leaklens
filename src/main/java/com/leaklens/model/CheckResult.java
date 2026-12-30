package com.leaklens.model;

/** What an investigation can say about one place where a credential could be. */
public enum CheckResult {

    PRESENT("Present"),
    /** Not found by an investigation that looked everywhere it was found before. */
    ABSENT("Verified absent"),
    /** Not found, but something was not examined. This never counts as absent. */
    INCONCLUSIVE("Not verified");

    private final String displayName;

    CheckResult(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
