package com.leaklens.service;

import java.sql.SQLException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.leaklens.database.Daos;
import com.leaklens.database.Database;
import com.leaklens.exception.CaseException;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.SecretInNoteException;
import com.leaklens.model.AuditAction;
import com.leaklens.model.BlastRadius;
import com.leaklens.model.CaseEvent;
import com.leaklens.model.CaseEventKind;
import com.leaklens.model.CaseFile;
import com.leaklens.model.CaseProgress;
import com.leaklens.model.CheckResult;
import com.leaklens.model.ExposureCase;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.Investigation;
import com.leaklens.model.InvestigationScope;
import com.leaklens.model.ProjectExposures;
import com.leaklens.model.SavedInvestigation;
import com.leaklens.model.SavedProject;

/** Keeps one case for each credential, from its detection until it is dealt with. */
public class ExposureCaseService {

    /** Long enough for an explanation, and short enough to check for credentials quickly. */
    public static final int LONGEST_NOTE = 2_000;

    private final Database database;
    private final NoteGuard noteGuard;
    private final RemediationVerificationService verification =
            new RemediationVerificationService();
    private final BlastRadiusService blastRadius = new BlastRadiusService();

    ExposureCaseService(Database database, NoteGuard noteGuard) {
        this.database = database;
        this.noteGuard = noteGuard;
    }

    /**
     * Opens a case for each new credential, and records what the investigation says about every
     * case of the project. Runs in the transaction that saves the investigation.
     */
    void record(Daos daos, long projectId, Investigation investigation) throws SQLException {
        // Milliseconds are what the database keeps, so the order of events stays the same.
        Instant now = Instant.ofEpochMilli(Instant.now().toEpochMilli());
        Set<String> known = new HashSet<>();
        for (ExposureCase item : daos.cases().findByProject(projectId)) {
            known.add(item.fingerprint());
        }
        for (ExposureTimeline timeline : investigation.timelines()) {
            if (!known.contains(timeline.fingerprint())) {
                long id = daos.cases().insert(projectId, timeline.fingerprint(), timeline.type(),
                        timeline.maskedPreview());
                daos.cases().addEvent(id, CaseEvent.automatic(CaseEventKind.OPENED, "", now));
            }
        }
        Map<String, Set<InvestigationScope>> scopes = daos.investigations().findScopes(projectId);
        for (ExposureCase item : daos.cases().findByProject(projectId)) {
            // A statement made while the investigation was running is newer than its results.
            if (item.events().stream().anyMatch(event -> event.byUser()
                    && event.kind() == CaseEventKind.ROTATION_ATTESTED
                    && event.createdAt().isAfter(investigation.startedAt()))) {
                continue;
            }
            CaseEvent check = verification.check(item.fingerprint(), investigation,
                    scopes.getOrDefault(item.fingerprint(), Set.of()), now);
            CaseProgress before = item.progress();
            boolean news = !check.current().equals(before.current())
                    || !check.history().equals(before.history())
                    || before.rotationAttested() && !before.checkedAfter();
            if (news) {
                daos.cases().addEvent(item.id(), check);
            }
            if (hasReturned(before, check)) {
                daos.cases().addEvent(item.id(), CaseEvent.automatic(CaseEventKind.REOPENED,
                        "An investigation found the credential again.", now));
            }
        }
    }

    /** History that was already there when the user closed the case is no reason to reopen it. */
    private static boolean hasReturned(CaseProgress before, CaseEvent check) {
        Optional<CheckResult> present = Optional.of(CheckResult.PRESENT);
        return before.ending().equals(Optional.of(CaseEventKind.CLOSED))
                && (check.current().equals(present) || check.history().equals(present)
                && before.history().equals(Optional.of(CheckResult.ABSENT)));
    }

    public List<ExposureCase> findCases(long projectId) throws DatabaseException {
        return database.inTransaction(daos -> daos.cases().findByProject(projectId));
    }

    /** Returns a case with the evidence for it, or nothing if its project was deleted. */
    public Optional<CaseFile> findCase(long caseId) throws DatabaseException {
        return database.inTransaction(daos -> {
            Optional<ExposureCase> found = daos.cases().findById(caseId);
            if (found.isEmpty()) {
                return Optional.empty();
            }
            ExposureCase item = found.get();
            Optional<SavedInvestigation> latest =
                    daos.investigations().findLatest(item.projectId());
            Optional<ExposureTimeline> timeline =
                    latest.flatMap(saved -> findTimeline(saved, item));
            Optional<SavedInvestigation> evidence = timeline.isPresent() ? latest
                    : daos.investigations().findLatest(item.projectId(), item.fingerprint());
            boolean stillFound = timeline.isPresent();
            timeline = evidence.flatMap(saved -> findTimeline(saved, item));
            Optional<BlastRadius> radius = timeline.map(value ->
                    blastRadius.assess(value, evidence.get().investigation().finishedAt()));
            return Optional.of(
                    new CaseFile(item, latest, evidence, timeline, radius, stillFound));
        });
    }

    private static Optional<ExposureTimeline> findTimeline(SavedInvestigation saved,
            ExposureCase item) {
        return saved.investigation().timelines().stream().filter(timeline ->
                timeline.fingerprint().equals(item.fingerprint())).findFirst();
    }

    /** Returns the cases of a project with its newest investigation, or nothing if it is gone. */
    public Optional<ProjectExposures> findExposures(long projectId) throws DatabaseException {
        return database.inTransaction(daos -> {
            Optional<SavedProject> project = daos.projects().findById(projectId);
            if (project.isEmpty()) {
                return Optional.empty();
            }
            Optional<SavedInvestigation> latest = daos.investigations().findLatest(projectId);
            List<ExposureCase> cases = daos.cases().findByProject(projectId);
            Map<Long, BlastRadius> radii = new HashMap<>();
            for (ExposureCase item : cases) {
                latest.flatMap(saved -> findTimeline(saved, item)).ifPresent(timeline ->
                        radii.put(item.id(), blastRadius.assess(timeline,
                                latest.get().investigation().finishedAt())));
            }
            return Optional.of(new ProjectExposures(project.get(), latest, cases, radii));
        });
    }

    /**
     * Records a step the user takes.
     *
     * @param text a note or reason. Some steps need one
     * @throws CaseException         if the case does not allow this step now
     * @throws SecretInNoteException if the text seems to contain a credential
     */
    public ExposureCase takeStep(long caseId, CaseEventKind step, String text)
            throws DatabaseException, CaseException, SecretInNoteException {
        String note = text.strip();
        if (note.length() > LONGEST_NOTE) {
            throw new CaseException("The text is too long.",
                    "Use at most " + LONGEST_NOTE + " characters.");
        }
        ExposureCase before = load(caseId);
        noteGuard.check(note, database.inTransaction(
                daos -> daos.projects().findFingerprints(before.projectId())));
        // Checked again below, in case another window changed the case in the meantime.
        requireAllowed(before, step, note);
        Map<String, CaseException> refused = new HashMap<>();
        ExposureCase after = database.inTransaction(daos -> {
            ExposureCase item = daos.cases().findById(caseId).orElseThrow();
            try {
                requireAllowed(item, step, note);
            } catch (CaseException e) {
                refused.put("", e);
                return item;
            }
            Instant now = Instant.now();
            daos.cases().addEvent(caseId, CaseEvent.byUser(step, note, now));
            // The text itself is left out of the log.
            daos.auditLogs().insert(item.projectId(), AuditAction.CASE_UPDATED,
                    item.number() + ": " + step.displayName(), now);
            return daos.cases().findById(caseId).orElseThrow();
        });
        if (!refused.isEmpty()) {
            throw refused.get("");
        }
        return after;
    }

    /** Records that a report left the application. */
    void logReport(ExposureCase item, String format) throws DatabaseException {
        database.inTransaction(daos -> {
            daos.auditLogs().insert(item.projectId(), AuditAction.REPORT_EXPORTED,
                    item.number() + ": " + format + " report", Instant.now());
            return null;
        });
    }

    /** Returns the newest investigation of a project, if there is one. */
    public Optional<SavedInvestigation> findLatestInvestigation(long projectId)
            throws DatabaseException {
        return database.inTransaction(daos -> daos.investigations().findLatest(projectId));
    }

    /** Returns every project that has been investigated, by name. */
    public List<SavedProject> findInvestigatedProjects() throws DatabaseException {
        return database.inTransaction(daos -> {
            List<Long> ids = daos.investigations().findProjectIds();
            return daos.projects().findAll().stream()
                    .filter(project -> ids.contains(project.id())).toList();
        });
    }

    private ExposureCase load(long caseId) throws DatabaseException, CaseException {
        return database.inTransaction(daos -> daos.cases().findById(caseId))
                .orElseThrow(() -> new CaseException("This case no longer exists.",
                        "Its project was deleted from the history."));
    }

    private static void requireAllowed(ExposureCase item, CaseEventKind step, String note)
            throws CaseException {
        CaseProgress progress = item.progress();
        if (!progress.allows(step)) {
            throw new CaseException("This step is not possible now.",
                    step == CaseEventKind.CLOSED ? progress.whatPreventsClosing().orElseThrow()
                            : "The case has changed. Look at its current state first.");
        }
        boolean needsText = step == CaseEventKind.NOTE || step == CaseEventKind.DISMISSED
                || step == CaseEventKind.CLOSED && progress.needsReasonToClose();
        if (needsText && note.isEmpty()) {
            throw new CaseException(step == CaseEventKind.NOTE ? "The note is empty."
                    : "A reason is needed.", switch (step) {
                        case NOTE -> "Type a note first.";
                        case DISMISSED -> "Explain why this is not a real credential.";
                        default -> "Explain why the value can stay in the Git history.";
                    });
        }
    }
}
