package com.leaklens.service;

import java.nio.file.Path;

import com.leaklens.analysis.FingerprintKeyStore;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.config.SettingsStore;
import com.leaklens.database.Database;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.FingerprintKeyException;

/** Everything the user interface needs to do its work. */
public final class ApplicationServices {

    private final DataFolder folder;
    private final SettingsStore settings;
    private final HistoryService history;
    private final ReportService reports;
    private final DetectionEngine detectionEngine = DetectionEngine.createDefault();
    private final Fingerprinter fingerprinter;

    private ApplicationServices(DataFolder folder, Database database, byte[] key) {
        this.folder = folder;
        this.settings = openSettings(folder);
        this.fingerprinter = new Fingerprinter(key);
        this.history = new HistoryService(database, new NoteGuard(detectionEngine, fingerprinter));
        this.reports = new ReportService(history);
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
        return new ScanService(settings.current().scanOptions(), detectionEngine, fingerprinter);
    }

    /** Creates a runner that scans with the settings as they are now and saves the outcome. */
    public ScanRunner scanRunner() {
        return new ScanRunner(scans(), history);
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
