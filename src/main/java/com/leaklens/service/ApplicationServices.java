package com.leaklens.service;

import java.nio.file.Path;

import com.leaklens.analysis.FingerprintKeyStore;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.analysis.SourceAnalyzer;
import com.leaklens.config.SettingsStore;
import com.leaklens.database.Database;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.FingerprintKeyException;
import com.leaklens.scanner.ScanOptions;

/** Everything the user interface needs to do its work. */
public final class ApplicationServices {

    private final DataFolder folder;
    private final SettingsStore settings;
    private final HistoryService history;
    private final ExposureCaseService cases;
    private final ReportService reports;
    private final Database database;
    private final DetectionEngine detectionEngine = DetectionEngine.createDefault();
    private final SourceAnalyzer analyzer;

    private ApplicationServices(DataFolder folder, Database database, byte[] key) {
        this.folder = folder;
        this.database = database;
        this.settings = openSettings(folder);
        Fingerprinter fingerprinter = new Fingerprinter(key);
        this.analyzer = new SourceAnalyzer(detectionEngine, fingerprinter);
        NoteGuard noteGuard = new NoteGuard(detectionEngine, fingerprinter);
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
            throws DatabaseException, FingerprintKeyException {
        folder.copyFrom(earlier);
        return open(folder.path());
    }

    /** Opens the database and key in a folder, creating them the first time. */
    public static ApplicationServices open(Path path)
            throws DatabaseException, FingerprintKeyException {
        DataFolder folder = new DataFolder(path);
        Database database = Database.open(folder.database());
        byte[] key = new FingerprintKeyStore(folder.fingerprintKey()).loadOrCreate();
        return new ApplicationServices(folder, database, key);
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
