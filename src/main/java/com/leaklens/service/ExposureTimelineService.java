package com.leaklens.service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import com.leaklens.analysis.KnownCredential;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.database.Database;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.LeakLensException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.forensics.HistoryInvestigator;
import com.leaklens.forensics.TimelineProgress;
import com.leaklens.git.GitRepository;
import com.leaklens.git.HistoryLimits;
import com.leaklens.model.AuditAction;
import com.leaklens.model.Investigation;
import com.leaklens.model.SavedInvestigation;
import com.leaklens.model.SavedProject;
import com.leaklens.model.ScanResult;
import com.leaklens.scanner.DirectoryValidator;
import com.leaklens.scanner.ScanOptions;

/** Investigates when each credential in a project appeared, and saves the evidence. */
public class ExposureTimelineService {

    private final Database database;
    private final ScanService scans;
    private final HistoryInvestigator investigator;

    public ExposureTimelineService(Database database, SourceAnalyzer analyzer, ScanOptions options) {
        this.database = database;
        this.scans = new ScanService(options, analyzer);
        this.investigator = new HistoryInvestigator(analyzer, options, HistoryLimits.defaults());
    }

    /**
     * Examines the current files and the Git history. Interrupting the current thread cancels
     * the work, and nothing is saved then.
     *
     * @param folder top folder of a Git repository, as typed by the user
     */
    public SavedInvestigation investigate(String folder, ScanListener current,
            TimelineProgress history) throws LeakLensException {
        Path directory = new DirectoryValidator().validate(folder);
        // Checked first, so the user does not wait for a scan before hearing about a problem.
        GitRepository.open(directory);
        ScanResult scan = scans.scan(directory, current);
        Map<String, KnownCredential> known = database.inTransaction(daos -> {
            Optional<SavedProject> project = daos.projects().findByRoot(directory);
            return project.isPresent() ? daos.investigations().findKnown(project.get().id())
                    : Map.of();
        });
        Investigation investigation = investigator.investigate(scan, known, history);
        if (Thread.currentThread().isInterrupted()) {
            throw new ScanCancelledException();
        }
        long id = save(investigation);
        return new SavedInvestigation(id, investigation);
    }

    private long save(Investigation investigation) throws DatabaseException {
        return database.inTransaction(daos -> {
            Instant now = Instant.now();
            long project = daos.projects().findOrCreate(investigation.project(), now).id();
            long id = daos.investigations().insert(project, investigation);
            daos.auditLogs().insert(project, AuditAction.INVESTIGATION_SAVED,
                    investigation.project().name() + ": " + investigation.timelines().size()
                            + " credentials in " + investigation.commits() + " commits", now);
            return id;
        });
    }

    /** Returns the newest investigation of a project, if there is one. */
    public Optional<SavedInvestigation> findLatest(long projectId) throws DatabaseException {
        return database.inTransaction(daos -> daos.investigations().findLatest(projectId));
    }
}
