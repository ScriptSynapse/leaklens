package com.leaklens.service;

import java.nio.file.Path;

import com.leaklens.analysis.FingerprintKeyStore;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.database.Database;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.DatabaseException;
import com.leaklens.exception.FingerprintKeyException;
import com.leaklens.scanner.ScanOptions;

/**
 * Everything the user interface needs to do its work.
 *
 * @param scans   runs scans
 * @param history saves scans and reads them back
 */
public record ApplicationServices(ScanService scans, HistoryService history) {

    /** The folder that holds the database and the fingerprint key. */
    public static Path defaultDataFolder() {
        return Path.of(System.getProperty("user.home"), ".leaklens");
    }

    /** Opens the database and key in a folder, creating them the first time. */
    public static ApplicationServices open(Path dataFolder)
            throws DatabaseException, FingerprintKeyException {
        Database database = Database.open(dataFolder.resolve("leaklens.db"));
        byte[] key = new FingerprintKeyStore(dataFolder.resolve("fingerprint.key")).loadOrCreate();
        return new ApplicationServices(
                new ScanService(ScanOptions.defaults(), DetectionEngine.createDefault(),
                        new Fingerprinter(key)),
                new HistoryService(database));
    }
}
