package com.leaklens.model;

/** What happened to a finding between an earlier scan and a later one. */
public enum ScanChange {

    NEW("New", "Not found in any earlier scan"),
    RECURRING("Recurring", "Was gone in the earlier scan, but is back"),
    UNCHANGED("Unchanged", "Found in both scans"),
    NOT_DETECTED("No longer detected", "Found only in the earlier scan");

    private final String displayName;
    private final String explanation;

    ScanChange(String displayName, String explanation) {
        this.displayName = displayName;
        this.explanation = explanation;
    }

    public String displayName() {
        return displayName;
    }

    public String explanation() {
        return explanation;
    }
}
