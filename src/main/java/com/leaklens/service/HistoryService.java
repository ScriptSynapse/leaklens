package com.leaklens.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.leaklens.analysis.ScanComparator;
import com.leaklens.database.Database;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.SecretInNoteException;
import com.leaklens.model.AuditAction;
import com.leaklens.model.AuditEntry;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingKey;
import com.leaklens.model.FindingStatus;
import com.leaklens.model.Project;
import com.leaklens.model.SavedProject;
import com.leaklens.model.ScanComparison;
import com.leaklens.model.ScanResult;
import com.leaklens.model.ScanStatus;
import com.leaklens.model.ScanSummary;
import com.leaklens.model.ScannedFinding;
import com.leaklens.model.Sightings;
import com.leaklens.model.TrackedFinding;

/**
 * Saves scans and reads them back.
 *
 * <p>Every change and its audit log entry are saved in the same transaction, so the log can
 * never disagree with the data.
 */
public class HistoryService {

    private final Database database;
    private final NoteGuard noteGuard;

    public HistoryService(Database database, NoteGuard noteGuard) {
        this.database = database;
        this.noteGuard = noteGuard;
    }

    /** Saves a completed scan with all of its findings. */
    public ScanSummary save(ScanResult result) throws DatabaseException {
        return database.inTransaction(daos -> {
            Instant now = Instant.now();
            long projectId = daos.projects().findOrCreate(result.project(), now).id();
            long scanId = daos.scans().insert(projectId, result);
            daos.findings().insertAll(scanId, result.findings());
            ScanSummary summary = daos.scans().findById(scanId).orElseThrow();
            daos.auditLogs().insert(projectId, AuditAction.SCAN_SAVED, summary.projectName() + ": "
                    + summary.filesScanned() + " files scanned, " + summary.totalFindings()
                    + " findings", now);
            return summary;
        });
    }

    /** Records a scan that did not complete. It has no findings, as it did not see every file. */
    public void saveUnfinished(Project project, Instant startedAt, int filesAnalysed,
            ScanStatus status) throws DatabaseException {
        database.inTransaction(daos -> {
            Instant now = Instant.now();
            long projectId = daos.projects().findOrCreate(project, now).id();
            daos.scans().insertUnfinished(projectId, status, startedAt, now, filesAnalysed);
            daos.auditLogs().insert(projectId, AuditAction.SCAN_STOPPED,
                    project.name() + ": " + status.displayName(), now);
            return null;
        });
    }

    public Optional<SavedProject> findProject(long projectId) throws DatabaseException {
        return database.inTransaction(daos -> daos.projects().findById(projectId));
    }

    public List<SavedProject> findProjects() throws DatabaseException {
        return database.inTransaction(daos -> daos.projects().findAll());
    }

    /** Returns every completed scan of one project, newest first. */
    public List<ScanSummary> findScans(long projectId) throws DatabaseException {
        return database.inTransaction(daos -> daos.scans().findByProject(projectId));
    }

    /** Returns the latest completed scans of all projects, newest first. */
    public List<ScanSummary> findRecentScans(int limit) throws DatabaseException {
        return database.inTransaction(daos -> daos.scans().findRecent(limit));
    }

    /** Counts all completed scans that are saved. */
    public int countScans() throws DatabaseException {
        return database.inTransaction(daos -> daos.scans().countCompleted());
    }

    /** Returns the latest scans of all projects, including those that did not complete. */
    public List<ScanSummary> findScanLog(int limit) throws DatabaseException {
        return database.inTransaction(daos -> daos.scans().findRecentWithUnfinished(limit));
    }

    /** Returns a scan's findings, highest risk first, with the user's latest decisions. */
    public List<Finding> findFindings(long scanId) throws DatabaseException {
        return database.inTransaction(daos -> daos.findings().findByScan(scanId));
    }

    /** Returns the newest completed scan of each project. */
    public List<ScanSummary> findLatestScans() throws DatabaseException {
        return database.inTransaction(daos -> daos.scans().findLatestOfEachProject());
    }

    /** Returns the findings of several scans, highest risk first. */
    public List<ScannedFinding> findFindings(List<ScanSummary> scans) throws DatabaseException {
        return database.inTransaction(daos -> {
            List<ScannedFinding> findings = new ArrayList<>();
            for (ScanSummary scan : scans) {
                for (Finding finding : daos.findings().findByScan(scan.id())) {
                    findings.add(new ScannedFinding(scan, finding));
                }
            }
            findings.sort(Comparator.comparingInt(
                    (ScannedFinding item) -> item.finding().getRiskScore()).reversed());
            return findings;
        });
    }

    /** Returns the scan of the same project that came just before the given one. */
    public Optional<ScanSummary> findPreviousScan(ScanSummary scan) throws DatabaseException {
        return findScans(scan.projectId()).stream()
                .dropWhile(other -> other.id() != scan.id())
                .skip(1)
                .findFirst();
    }

    /** Shows what changed between two scans of the same project. */
    public ScanComparison compare(ScanSummary baseline, ScanSummary current)
            throws DatabaseException {
        return database.inTransaction(daos -> new ScanComparator().compare(
                baseline, daos.findings().findByScan(baseline.id()),
                current, daos.findings().findByScan(current.id()),
                daos.findings().findKeysBefore(baseline)));
    }

    /**
     * Returns every secret found in any saved scan, highest risk first. Each secret in each file
     * appears once, as it was in the newest scan that found it.
     */
    public List<TrackedFinding> findTrackedFindings() throws DatabaseException {
        return database.inTransaction(daos -> {
            List<TrackedFinding> tracked = new ArrayList<>();
            for (ScanSummary latest : daos.scans().findLatestOfEachProject()) {
                Map<FindingKey, Sightings> sightings =
                        daos.findings().findSightings(latest.projectId());
                Map<FindingKey, Instant> decisions =
                        daos.remediations().findDecisionTimes(latest.projectId());
                // Only scans that were the last to see something need to be loaded.
                Set<Long> lastScans = sightings.values().stream()
                        .map(Sightings::lastScanId).collect(Collectors.toSet());
                List<ScanSummary> scans = daos.scans().findByProject(latest.projectId()).stream()
                        .filter(scan -> lastScans.contains(scan.id())).toList();
                for (ScanSummary scan : scans) {
                    Set<FindingKey> added = new HashSet<>();
                    for (Finding finding : daos.findings().findByScan(scan.id())) {
                        FindingKey key = FindingKey.of(finding);
                        Sightings seen = sightings.get(key);
                        if (seen.lastScanId() == scan.id() && added.add(key)) {
                            tracked.add(new TrackedFinding(new ScannedFinding(scan, finding), seen,
                                    seen.lastScanId() == latest.id(),
                                    Optional.ofNullable(decisions.get(key))));
                        }
                    }
                }
            }
            tracked.sort(Comparator.comparingInt(
                    (TrackedFinding item) -> item.finding().getRiskScore()).reversed());
            return tracked;
        });
    }

    /** Records that a report left the application. */
    public void logReport(ScanSummary scan, String format) throws DatabaseException {
        database.inTransaction(daos -> {
            daos.auditLogs().insert(scan.projectId(), AuditAction.REPORT_EXPORTED,
                    scan.projectName() + ": " + format + " report of the scan from "
                            + scan.finishedAt(), Instant.now());
            return null;
        });
    }

    /**
     * Saves the user's decision about a finding, then updates the given object to match. It
     * applies to the same secret in the same file in every scan of the project.
     *
     * @throws SecretInNoteException if the note seems to contain a credential
     */
    public void updateFinding(long projectId, Finding finding, FindingStatus status, String note)
            throws DatabaseException, SecretInNoteException {
        String cleanNote = note.strip();
        noteGuard.check(cleanNote,
                database.inTransaction(daos -> daos.projects().findFingerprints(projectId)));
        database.inTransaction(daos -> {
            Instant now = Instant.now();
            daos.remediations().save(projectId, finding, status, cleanNote, now);
            // The note itself is left out of the log, because it is free text.
            daos.auditLogs().insert(projectId, AuditAction.FINDING_UPDATED,
                    finding.getType().displayName() + " in " + finding.getRelativePath()
                            + " set to " + status.displayName(), now);
            return null;
        });
        finding.setStatus(status);
        finding.setRemediationNote(cleanNote);
    }

    /** Deletes a scan and its findings. Returns false if it no longer exists. */
    public boolean deleteScan(long scanId) throws DatabaseException {
        return database.inTransaction(daos -> {
            Optional<ScanSummary> scan = daos.scans().findById(scanId);
            if (scan.isEmpty()) {
                return false;
            }
            daos.scans().delete(scanId);
            daos.auditLogs().insert(scan.get().projectId(), AuditAction.SCAN_DELETED,
                    scan.get().projectName() + ": scan from " + scan.get().finishedAt(), Instant.now());
            return true;
        });
    }

    /**
     * Deletes a project's history from LEAKLENS, but never the project's own files. Returns
     * false if it no longer exists.
     */
    public boolean deleteProject(long projectId) throws DatabaseException {
        return database.inTransaction(daos -> {
            Optional<SavedProject> project = daos.projects().findById(projectId);
            if (project.isEmpty()) {
                return false;
            }
            daos.projects().delete(projectId);
            daos.auditLogs().insert(null, AuditAction.PROJECT_DELETED,
                    project.get().project().name(), Instant.now());
            return true;
        });
    }

    /** Returns the user's latest decisions about findings, newest first. */
    public List<AuditEntry> findDecisions(int limit) throws DatabaseException {
        return database.inTransaction(
                daos -> daos.auditLogs().findRecent(AuditAction.FINDING_UPDATED, limit));
    }

    /** Returns the latest audit log entries, newest first. */
    public List<AuditEntry> findAuditLog(int limit) throws DatabaseException {
        return database.inTransaction(daos -> daos.auditLogs().findRecent(limit));
    }
}
