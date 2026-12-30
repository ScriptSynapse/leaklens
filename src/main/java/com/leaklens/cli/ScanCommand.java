package com.leaklens.cli;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import com.leaklens.config.Settings;
import com.leaklens.model.Severity;
import com.leaklens.output.OutputFormat;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;

/**
 * The arguments of "leaklens scan".
 *
 * @param folder     folder to scan
 * @param staged     whether to check only what is staged for the next Git commit
 * @param format     form of the report
 * @param failOn     least severe finding that makes the command fail
 * @param options    which files are scanned
 * @param exclusions files and folders to leave out
 * @param output     file for the report, or empty to print it
 */
record ScanCommand(String folder, boolean staged, OutputFormat format, Severity failOn,
        ScanOptions options, PathExclusions exclusions, Optional<String> output) {

    private static final int BYTES_PER_MB = 1024 * 1024;

    static ScanCommand parse(List<String> arguments) throws UsageException {
        String folder = null;
        boolean staged = false;
        OutputFormat format = OutputFormat.TEXT;
        Severity failOn = Severity.MEDIUM;
        ScanOptions options = ScanOptions.forDevelopers();
        List<String> patterns = new ArrayList<>();
        String output = null;
        Set<String> used = new HashSet<>();

        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            if (!argument.startsWith("-")) {
                if (folder != null) {
                    throw new UsageException("Only one folder can be scanned at a time. Put "
                            + "patterns and names with spaces in quotes.");
                }
                folder = argument;
                continue;
            }
            // Both "--format json" and "--format=json" are usual.
            int equals = argument.indexOf('=');
            String name = equals < 0 ? argument : argument.substring(0, equals);
            if (!Set.of("--staged", "--format", "--fail-on", "--exclude", "--max-file-size",
                    "--output").contains(name)) {
                throw new UsageException("Unknown option: " + name);
            }
            if (!used.add(name) && !name.equals("--exclude")) {
                throw new UsageException("This option can only be used once: " + name);
            }
            if (name.equals("--staged")) {
                if (equals >= 0) {
                    throw new UsageException("This option has no value: " + name);
                }
                staged = true;
                continue;
            }
            String value = equals >= 0 ? argument.substring(equals + 1)
                    : ++i < arguments.size() ? arguments.get(i) : "";
            if (value.isBlank() || equals < 0 && value.startsWith("--")) {
                throw new UsageException("This option needs a value: " + name);
            }
            switch (name) {
                case "--format" -> format = choose(name, value, OutputFormat.values());
                case "--fail-on" -> failOn = choose(name, value, Severity.values());
                case "--max-file-size" -> options = new ScanOptions(options.extensions(),
                        options.excludedDirectories(), parseSize(value));
                case "--output" -> output = value;
                default -> patterns.add(value);
            }
        }
        return new ScanCommand(folder == null ? "." : folder, staged, format, failOn,
                options, parseExclusions(patterns), Optional.ofNullable(output));
    }

    private static PathExclusions parseExclusions(List<String> patterns) throws UsageException {
        for (String pattern : patterns) {
            try {
                PathExclusions.of(List.of(pattern));
            } catch (IllegalArgumentException e) {
                throw new UsageException("The pattern \"" + pattern + "\" is not valid: "
                        + e.getMessage() + ".");
            }
        }
        return PathExclusions.of(patterns);
    }

    private static <T extends Enum<T>> T choose(String option, String value, T[] choices)
            throws UsageException {
        List<String> names = new ArrayList<>();
        for (T choice : choices) {
            String name = choice.name().toLowerCase(Locale.ROOT);
            if (name.equals(value.toLowerCase(Locale.ROOT))) {
                return choice;
            }
            names.add(name);
        }
        throw new UsageException(option + " must be one of: " + String.join(", ", names));
    }

    private static long parseSize(String value) throws UsageException {
        try {
            int megabytes = Integer.parseInt(value);
            if (megabytes >= 1 && megabytes <= Settings.MAXIMUM_FILE_SIZE_MB) {
                return (long) megabytes * BYTES_PER_MB;
            }
        } catch (NumberFormatException e) {
            // Explained below, together with numbers outside the range.
        }
        throw new UsageException("--max-file-size must be a whole number of megabytes from 1 to "
                + Settings.MAXIMUM_FILE_SIZE_MB);
    }
}
