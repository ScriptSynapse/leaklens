package com.leaklens.service;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import com.leaklens.analysis.FingerprintKeyStore;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.config.SettingsStore;
import com.leaklens.database.Database;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.FingerprintKeyException;
import com.leaklens.exception.HistoryUnusableException;
import com.leaklens.exception.SecretInNoteException;
import com.leaklens.scanner.ScanOptions;

/** Everything the user interface needs to do its work. */
public final class ApplicationServices {

    /** Any fixed text would do, but it must never change. */
    private static final String KEY_CHECK_TEXT = "LEAKLENS key check";

    private final DataFolder folder;
    private final SettingsStore settings;
    private final HistoryService history;
    private final ExposureCaseService cases;
    private final ReportService reports;
    private final Database database;
    private final Fingerprinter fingerprinter;
    private final NoteGuard noteGuard;
    private final DetectionEngine detectionEngine = DetectionEngine.createDefault();
    private final SourceAnalyzer analyzer;

    private ApplicationServices(DataFolder folder, Database database, byte[] key) {
        this.folder = folder;
        this.database = database;
        this.settings = openSettings(folder);
        this.fingerprinter = new Fingerprinter(key);
        this.analyzer = new SourceAnalyzer(detectionEngine, fingerprinter);
        this.noteGuard = new NoteGuard(detectionEngine, fingerprinter);
        this.history = new HistoryService(database, noteGuard);
        this.cases = new ExposureCaseService(database, noteGuard);
        this.reports = new ReportService(history, cases);
    }

    /** Reads only the settings, which is quick enough to do before the window opens. */
    public static SettingsStore openSettings(DataFolder folder) {
        return new SettingsStore(folder.settings());
    }

    /** Opens the usual folder. The first time, it receives a copy of an earlier version's data. */
    public static ApplicationServices open(DataFolder folder, DataFolder earlier)
            throws DatabaseException, FingerprintKeyException, HistoryUnusableException {
        folder.copyFrom(earlier);
        return open(folder.path());
    }

    /**
     * Starts a new history when the old one cannot be used. The old files are kept, and the data
     * of an earlier version is not copied again, because it may be what is damaged.
     */
    public static ApplicationServices startNewHistory(DataFolder folder)
            throws DatabaseException, FingerprintKeyException, HistoryUnusableException {
        folder.setHistoryAside();
        return open(folder.path());
    }

    /** Opens the database and key in a folder, creating them the first time. */
    public static ApplicationServices open(Path path)
            throws DatabaseException, FingerprintKeyException, HistoryUnusableException {
        DataFolder folder = new DataFolder(path);
        folder.refuseEmptiedDatabase();
        Database database = Database.open(folder.database());
        byte[] key = new FingerprintKeyStore(folder.fingerprintKey())
                .load(!database.inTransaction(daos -> daos.keyCheck().hasFingerprints()));
        checkKey(database, new Fingerprinter(key));
        return new ApplicationServices(folder, database, key);
    }

    /**
     * Makes sure that the key belongs to the history. With another key nothing is recognised, and
     * a credential that is still in a project would seem to be gone.
     */
    private static void checkKey(Database database, Fingerprinter fingerprinter)
            throws DatabaseException, HistoryUnusableException {
        String expected = fingerprinter.fingerprint(KEY_CHECK_TEXT);
        boolean belongs = database.inTransaction(daos -> {
            Optional<String> saved = daos.keyCheck().find();
            if (saved.isPresent() && !saved.get().equals(expected)
                    && daos.keyCheck().hasFingerprints()) {
                return false;
            }
            daos.keyCheck().save(expected);
            return true;
        });
        if (!belongs) {
            throw new HistoryUnusableException("The key in fingerprint.key does not belong to "
                    + "your scan history, so LEAKLENS could not recognise earlier findings.");
        }
    }

    /** Creates a scanner that uses the settings as they are now. */
    public ScanService scans() {
        return scans(settings.current().scanOptions());
    }

    /** Creates a runner that scans with these options and saves the outcome. */
    public ScanRunner scanRunner(ScanOptions options) {
        return new ScanRunner(scans(options), history);
    }

    private ScanService scans(ScanOptions options) {
        return new ScanService(options, analyzer);
    }

    /** Creates a service that investigates Git history with these options. */
    public ExposureTimelineService timelines(ScanOptions options) {
        return new ExposureTimelineService(database, cases, analyzer, options);
    }

    /** Makes the fingerprints of this history, so that a check recognises its credentials. */
    public Fingerprinter fingerprinter() {
        return fingerprinter;
    }

    /**
     * Makes sure that a text does not contain a credential.
     *
     * @param known fingerprints of credentials to look for
     */
    public void checkText(String text, Set<String> known) throws SecretInNoteException {
        noteGuard.check(text, known);
    }

    public ExposureCaseService cases() {
        return cases;
    }

    public HistoryService history() {
        return history;
    }

    public ReportService reports() {
        return reports;
    }

    public SettingsStore settings() {
        return settings;
    }

    public Path dataFolder() {
        return folder.path();
    }
}
