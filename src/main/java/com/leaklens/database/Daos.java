package com.leaklens.database;

import java.sql.Connection;

/**
 * The data access objects (DAOs) for one transaction. Each DAO holds the SQL for one part of
 * the database, and all of them share the same connection.
 */
public final class Daos {

    private final ProjectDao projects;
    private final ScanDao scans;
    private final FindingDao findings;
    private final RemediationDao remediations;
    private final AuditLogDao auditLogs;
    private final InvestigationDao investigations;
    private final CaseDao cases;
    private final KeyCheckDao keyCheck;

    Daos(Connection connection) {
        this.projects = new ProjectDao(connection);
        this.scans = new ScanDao(connection);
        this.findings = new FindingDao(connection);
        this.remediations = new RemediationDao(connection);
        this.auditLogs = new AuditLogDao(connection);
        this.investigations = new InvestigationDao(connection);
        this.cases = new CaseDao(connection);
        this.keyCheck = new KeyCheckDao(connection);
    }

    public ProjectDao projects() {
        return projects;
    }

    public ScanDao scans() {
        return scans;
    }

    public FindingDao findings() {
        return findings;
    }

    public RemediationDao remediations() {
        return remediations;
    }

    public AuditLogDao auditLogs() {
        return auditLogs;
    }

    public InvestigationDao investigations() {
        return investigations;
    }

    public CaseDao cases() {
        return cases;
    }

    public KeyCheckDao keyCheck() {
        return keyCheck;
    }
}
