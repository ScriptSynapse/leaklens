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

    private final Path dataFolder;
    private final SettingsStore settings;
    private final HistoryService history;
    private final ReportService reports;
    private final DetectionEngine detectionEngine = DetectionEngine.createDefault();
    private final Fingerprinter fingerprinter;

    private ApplicationServices(Path dataFolder, Database database, byte[] key) {
        this.dataFolder = dataFolder;
        this.settings = openSettings(dataFolder);
        this.fingerprinter = new Fingerprinter(key);
        this.history = new HistoryService(database, new NoteGuard(detectionEngine, fingerprinter));
        this.reports = new ReportService(history);
    }

    /** The folder that holds the database, the fingerprint key and the settings. */
    public static Path defaultDataFolder() {
        return Path.of(System.getProperty("user.home"), ".leaklens");
    }

    /** Reads only the settings, which is quick enough to do before the window opens. */
    public static SettingsStore openSettings(Path dataFolder) {
        return new SettingsStore(dataFolder.resolve("settings.properties"));
    }

    /** Opens the database and key in a folder, creating them the first time. */
    public static ApplicationServices open(Path dataFolder)
            throws DatabaseException, FingerprintKeyException {
        Database database = Database.open(dataFolder.resolve("leaklens.db"));
        byte[] key = new FingerprintKeyStore(dataFolder.resolve("fingerprint.key")).loadOrCreate();
        return new ApplicationServices(dataFolder, database, key);
    }

    /** Creates a scanner that uses the settings as they are now. */
    public ScanService scans() {
        return new ScanService(settings.current().scanOptions(), detectionEngine, fingerprinter);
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
        return dataFolder;
    }
}
