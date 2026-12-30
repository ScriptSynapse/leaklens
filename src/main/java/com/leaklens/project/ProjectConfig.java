package com.leaklens.project;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.leaklens.detection.CustomRule;
import com.leaklens.model.Severity;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;

/**
 * What a project decides about its own scans in the file {@value #FILE}.
 *
 * <p>Anyone who can change the project can change this too. So it can add rules and accept
 * findings, but not switch off a rule, a limit or the protection of values.
 *
 * @param present      whether there is a configuration
 * @param exclusions   files and folders to leave out
 * @param maxFileSizeMb largest file to examine
 * @param failOn       least severe finding that makes a check fail
 * @param rules        additional rules
 * @param severities   severity that replaces the calculated one, by the identifier of the rule
 * @param suppressions accepted findings
 * @param baseline     name of the file with the findings that existed before
 */
public record ProjectConfig(boolean present, PathExclusions exclusions,
        Optional<Integer> maxFileSizeMb, Optional<Severity> failOn, List<CustomRule> rules,
        Map<String, Severity> severities, List<Suppression> suppressions,
        Optional<String> baseline) {

    public static final String FILE = ".leaklens.yml";

    private static final long BYTES_PER_MB = 1024L * 1024;

    /** For a project without a configuration. */
    public static final ProjectConfig NONE = new ProjectConfig(false, PathExclusions.NONE,
            Optional.empty(), Optional.empty(), List.of(), Map.of(), List.of(), Optional.empty());

    public ProjectConfig {
        rules = List.copyOf(rules);
        severities = Map.copyOf(severities);
        suppressions = List.copyOf(suppressions);
    }

    /**
     * Which files to scan.
     *
     * @param maximumMb largest file, if someone chose one for this scan
     */
    public ScanOptions scanOptions(Optional<Integer> maximumMb) {
        ScanOptions usual = ScanOptions.forDevelopers();
        return maximumMb.or(() -> maxFileSizeMb).map(megabytes -> new ScanOptions(
                usual.extensions(), usual.excludedDirectories(), megabytes * BYTES_PER_MB))
                .orElse(usual);
    }

    /** Returns the same configuration, but with every earlier finding counting again. */
    public ProjectConfig withoutBaseline() {
        return new ProjectConfig(present, exclusions, maxFileSizeMb, failOn, rules, severities,
                suppressions, Optional.empty());
    }
}
