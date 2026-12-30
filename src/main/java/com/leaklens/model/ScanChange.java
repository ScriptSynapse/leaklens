package com.leaklens.model;

/** What happened to a finding between an earlier scan and a later one. */
public enum ScanChange {

    NEW("+", "New", "Not found in any earlier scan"),
    RECURRING("\u21BB", "Recurring", "Was gone in the earlier scan, but is back"),
    UNCHANGED("=", "Unchanged", "Found in both scans"),
    NOT_DETECTED("\u2212", "No longer detected", "Found only in the earlier scan");

    private final String symbol;
    private final String displayName;
    private final String explanation;

    ScanChange(String symbol, String displayName, String explanation) {
        this.symbol = symbol;
        this.displayName = displayName;
        this.explanation = explanation;
    }

    /** Makes the change easy to spot in a long list. */
    public String symbol() {
        return symbol;
    }

    public String displayName() {
        return displayName;
    }

    public String explanation() {
        return explanation;
    }
}
