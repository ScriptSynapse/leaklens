package com.leaklens.model;

/** Changes that are recorded in the audit log. */
public enum AuditAction {

    SCAN_SAVED("Scan saved"),
    FINDING_UPDATED("Finding updated"),
    SCAN_DELETED("Scan deleted"),
    PROJECT_DELETED("Project deleted"),
    REPORT_EXPORTED("Report exported");

    private final String displayName;

    AuditAction(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
