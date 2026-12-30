package com.leaklens.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.Properties;

import com.leaklens.exception.SettingsException;

/** Keeps the settings in a properties file, next to the database. */
public class SettingsStore {

    private static final String EXTENSIONS = "scan.extensions";
    private static final String FOLDERS = "scan.skippedFolders";
    private static final String MEGABYTES = "scan.maximumFileSizeMb";
    private static final String REPORT_FOLDER = "reports.folder";

    private final Path file;
    private final String problem;
    /** Volatile, because one thread saves settings while a scan reads them on another. */
    private volatile Settings current;

    /** Reads the settings. A damaged file must not stop the application, so defaults replace it. */
    public SettingsStore(Path file) {
        this.file = file;
        Settings loaded = Settings.defaults();
        String failure = null;
        if (Files.exists(file)) {
            try {
                loaded = read(file);
            } catch (SettingsException | IOException | IllegalArgumentException e) {
                failure = "The saved settings could not be read, so the default settings are in use. "
                        + "Check them and save again.";
            }
        }
        this.current = loaded;
        this.problem = failure;
    }

    public Settings current() {
        return current;
    }

    /** Explains why the saved settings are not in use, if that is the case. */
    public Optional<String> problem() {
        return Optional.ofNullable(problem);
    }

    public void save(Settings settings) throws SettingsException {
        Properties properties = new Properties();
        properties.setProperty(EXTENSIONS, settings.extensionsText());
        properties.setProperty(FOLDERS, settings.foldersText());
        properties.setProperty(MEGABYTES, settings.megabytesText());
        properties.setProperty(REPORT_FOLDER, settings.reportFolder().toString());
        try {
            // Writing a second file first means a crash cannot leave half a settings file.
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                properties.store(writer, "LEAKLENS settings");
            }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new SettingsException("The settings could not be saved.",
                    "Check that the disk has free space, then try again.", e);
        }
        current = settings;
    }

    private static Settings read(Path file) throws IOException, SettingsException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        // Missing entries become empty text. Only the folder list may be empty.
        return Settings.parse(properties.getProperty(EXTENSIONS, ""),
                properties.getProperty(FOLDERS, ""), properties.getProperty(MEGABYTES, ""),
                properties.getProperty(REPORT_FOLDER, ""));
    }
}
