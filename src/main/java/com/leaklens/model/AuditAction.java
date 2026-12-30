package com.leaklens.model;

/** Changes that are recorded in the audit log. */
public enum AuditAction {

    SCAN_SAVED("Scan saved"),
    SCAN_STOPPED("Scan stopped"),
    FINDING_UPDATED("Finding updated"),
    SCAN_DELETED("Scan deleted"),
    PROJECT_DELETED("Project deleted"),
    REPORT_EXPORTED("Report exported"),
    INVESTIGATION_SAVED("Investigation saved"),
    CASE_UPDATED("Case updated");

    private final String displayName;

    AuditAction(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
