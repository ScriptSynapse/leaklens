package com.leaklens.config;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.leaklens.exception.SettingsException;
import com.leaklens.scanner.ScanOptions;

/**
 * Everything the user can configure.
 *
 * @param scanOptions  which files are scanned
 * @param reportFolder folder that is suggested when saving a report
 * @param theme        colours of the interface
 */
public record Settings(ScanOptions scanOptions, Path reportFolder, Theme theme) {

    public static final int MAXIMUM_FILE_SIZE_MB = 20;

    private static final int BYTES_PER_MB = 1024 * 1024;
    private static final Pattern EXTENSION = Pattern.compile("[\\p{L}\\p{N}_+-]+");
    private static final Pattern NOT_ALLOWED_IN_FOLDER_NAME = Pattern.compile("[\\\\/:*?\"<>|]");

    public static Settings defaults() {
        Path home = Path.of(System.getProperty("user.home"));
        Path documents = home.resolve("Documents");
        return new Settings(ScanOptions.defaults(), Files.isDirectory(documents) ? documents : home,
                Theme.DARK);
    }

    /**
     * Creates settings from text, as typed by the user or stored in the settings file.
     *
     * @param extensions   file types separated by spaces or commas
     * @param folders      folder names separated by commas or new lines, because they can
     *                     contain spaces
     * @param megabytes    largest file to scan
     * @param reportFolder full path of a folder
     * @param theme        colours of the interface, which are chosen and not typed
     */
    public static Settings parse(String extensions, String folders, String megabytes,
            String reportFolder, Theme theme) throws SettingsException {
        return new Settings(parseScanOptions(extensions, folders, megabytes),
                parseFolder(reportFolder), theme);
    }

    /** Creates only the part that decides which files are scanned. */
    public static ScanOptions parseScanOptions(String extensions, String folders, String megabytes)
            throws SettingsException {
        Set<String> types = split(extensions, "[\\s,;]+").stream()
                .map(type -> type.replaceFirst("^\\*?\\.", ""))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (types.isEmpty()) {
            throw new SettingsException("There are no file types to scan.",
                    "Enter at least one, such as java.");
        }
        for (String type : types) {
            if (!EXTENSION.matcher(type).matches()) {
                throw new SettingsException("\"" + type + "\" is not a file type.",
                        "Enter only the last part of a file name, such as java or env.");
            }
        }
        Set<String> skipped = split(folders, "[,;\\r\\n]+");
        for (String folder : skipped) {
            if (NOT_ALLOWED_IN_FOLDER_NAME.matcher(folder).find()) {
                throw new SettingsException("\"" + folder + "\" is not a folder name.",
                        "Enter only a name such as build, not a path.");
            }
        }
        return new ScanOptions(types, skipped, parseSize(megabytes));
    }

    public Settings withTheme(Theme newTheme) {
        return new Settings(scanOptions, reportFolder, newTheme);
    }

    public String extensionsText() {
        return join(scanOptions.extensions(), " ");
    }

    public String foldersText() {
        return join(scanOptions.excludedDirectories(), ", ");
    }

    public String megabytesText() {
        return String.valueOf(scanOptions.maxFileSizeBytes() / BYTES_PER_MB);
    }

    private static long parseSize(String text) throws SettingsException {
        try {
            int megabytes = Integer.parseInt(text.strip());
            if (megabytes >= 1 && megabytes <= MAXIMUM_FILE_SIZE_MB) {
                return (long) megabytes * BYTES_PER_MB;
            }
        } catch (NumberFormatException e) {
            // Explained below, together with numbers outside the range.
        }
        throw new SettingsException("The largest file size is not valid.",
                "Enter a whole number from 1 to " + MAXIMUM_FILE_SIZE_MB + ".");
    }

    private static Path parseFolder(String text) throws SettingsException {
        try {
            Path folder = Path.of(text.strip());
            if (folder.isAbsolute()) {
                return folder;
            }
        } catch (InvalidPathException e) {
            // Explained below.
        }
        throw new SettingsException("The report folder is not valid.",
                "Choose a folder, or enter its full path.");
    }

    private static Set<String> split(String text, String separator) {
        return Arrays.stream(text.split(separator))
                .map(String::strip)
                .filter(part -> !part.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String join(Set<String> values, String separator) {
        return values.stream().sorted().collect(Collectors.joining(separator));
    }
}
