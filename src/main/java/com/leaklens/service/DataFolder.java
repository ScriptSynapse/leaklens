package com.leaklens.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import com.leaklens.config.AppInfo;
import com.leaklens.database.Database;
import com.leaklens.exception.DatabaseException;

/**
 * The folder that holds everything LEAKLENS keeps between sessions.
 *
 * @param path the folder, which does not have to exist yet
 */
public record DataFolder(Path path) {

    /**
     * Returns the usual folder, which Windows reserves for the data of programs. A development
     * version has a folder of its own. Otherwise it would upgrade the user's real history, which
     * the installed version could then no longer open.
     */
    public static DataFolder current() {
        String localData = System.getenv("LOCALAPPDATA");
        // Only Windows has this variable.
        return localData == null || localData.isBlank()
                ? earlier() : new DataFolder(Path.of(localData, folderName()));
    }

    private static String folderName() {
        return AppInfo.isDevelopmentVersion() ? "LEAKLENS-dev" : "LEAKLENS";
    }

    /** Returns the folder that version 1 used. */
    public static DataFolder earlier() {
        return new DataFolder(Path.of(System.getProperty("user.home"), ".leaklens"));
    }

    public Path database() {
        return path.resolve("leaklens.db");
    }

    public Path fingerprintKey() {
        return path.resolve("fingerprint.key");
    }

    public Path settings() {
        return path.resolve("settings.properties");
    }

    public Path windowState() {
        return path.resolve("window.properties");
    }

    /**
     * Copies the data of an earlier version, unless this folder already has a scan history. The
     * earlier folder is never changed, so the earlier version can still be used.
     */
    void copyFrom(DataFolder earlier) throws DatabaseException {
        if (Files.exists(database()) || Files.notExists(earlier.database())) {
            return;
        }
        try {
            Files.createDirectories(path);
            // Findings can only be recognised again with the key that belongs to them.
            copy(earlier.fingerprintKey(), fingerprintKey());
            copy(earlier.settings(), settings());
            // The database comes last, because it is what shows that the copy is complete.
            Database.copy(earlier.database(), database());
        } catch (IOException e) {
            throw new DatabaseException("Your scan history could not be copied from "
                    + earlier.path() + ". Nothing in that folder was changed.", e);
        }
    }

    private static void copy(Path source, Path target) throws IOException {
        if (Files.exists(source)) {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
