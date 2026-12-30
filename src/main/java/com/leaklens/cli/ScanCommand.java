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

/**
 * The arguments of "leaklens scan".
 *
 * @param folder     folder to scan
 * @param staged     whether to check only what is staged for the next Git commit
 * @param incremental whether to leave out files that an earlier scan found to be clean
 * @param format     form of the report
 * @param failOn     least severe finding that makes the command fail, if it was chosen
 * @param maximumMb  largest file to examine, if it was chosen
 * @param useConfig  whether to use the configuration of the project
 * @param exclusions files and folders to leave out
 * @param output     file for the report, or empty to print it
 */
record ScanCommand(String folder, boolean staged, boolean incremental, OutputFormat format,
        Optional<Severity> failOn, Optional<Integer> maximumMb, boolean useConfig,
        PathExclusions exclusions, Optional<String> output) {

    static ScanCommand parse(List<String> arguments) throws UsageException {
        String folder = null;
        boolean staged = false;
        boolean incremental = false;
        OutputFormat format = OutputFormat.TEXT;
        Severity failOn = null;
        Integer maximumMb = null;
        boolean useConfig = true;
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
            if (!Set.of("--staged", "--incremental", "--no-config", "--format", "--fail-on",
                    "--exclude", "--max-file-size", "--output").contains(name)) {
                throw new UsageException("Unknown option: " + name);
            }
            if (!used.add(name) && !name.equals("--exclude")) {
                throw new UsageException("This option can only be used once: " + name);
            }
            if (Set.of("--staged", "--incremental", "--no-config").contains(name)) {
                if (equals >= 0) {
                    throw new UsageException("This option has no value: " + name);
                }
                switch (name) {
                    case "--staged" -> staged = true;
                    case "--incremental" -> incremental = true;
                    default -> useConfig = false;
                }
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
                case "--max-file-size" -> maximumMb = parseSize(value);
                case "--output" -> output = value;
                default -> patterns.add(value);
            }
        }
        if (staged && incremental) {
            throw new UsageException("Use either --staged or --incremental.");
        }
        return new ScanCommand(folder == null ? "." : folder, staged, incremental, format,
                Optional.ofNullable(failOn), Optional.ofNullable(maximumMb), useConfig,
                parseExclusions(patterns), Optional.ofNullable(output));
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

    private static int parseSize(String value) throws UsageException {
        try {
            int megabytes = Integer.parseInt(value);
            if (megabytes >= 1 && megabytes <= Settings.MAXIMUM_FILE_SIZE_MB) {
                return megabytes;
            }
        } catch (NumberFormatException e) {
            // Explained below, together with numbers outside the range.
        }
        throw new UsageException("--max-file-size must be a whole number of megabytes from 1 to "
                + Settings.MAXIMUM_FILE_SIZE_MB);
    }
}
