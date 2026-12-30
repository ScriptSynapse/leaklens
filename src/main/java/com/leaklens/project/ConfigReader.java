package com.leaklens.project;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

import com.leaklens.config.Settings;
import com.leaklens.detection.CustomRule;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.ConfigException;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Severity;
import com.leaklens.scanner.PathExclusions;

/**
 * Reads the configuration of a project. A mistake stops the scan, because ignoring it could
 * silently change what is scanned.
 */
public final class ConfigReader {

    static final Pattern FINDING_ID = Pattern.compile("LL-[0-9A-F]{12}");

    private static final Pattern RULE_ID = Pattern.compile("custom\\.[a-z0-9]+(?:-[a-z0-9]+)*");
    private static final String OTHER_FILE = ".leaklens.yaml";
    private static final int MAXIMUM_BYTES = 512 * 1024;
    private static final int MAXIMUM_PATTERNS = 500;
    private static final int MAXIMUM_RULES = 50;
    private static final int MAXIMUM_SUPPRESSIONS = 2_000;
    private static final int MAXIMUM_NAME = 80;
    private static final int MAXIMUM_TEXT = 500;
    private static final int MAXIMUM_EXPRESSION = 2_000;

    private ConfigReader() {
    }

    /**
     * Reads the file from a folder, but does not look in the folders above it.
     *
     * @return {@link ProjectConfig#NONE} if there is no such file
     */
    public static ProjectConfig read(Path folder) throws ConfigException {
        if (Files.exists(folder.resolve(OTHER_FILE), LinkOption.NOFOLLOW_LINKS)) {
            throw new ConfigException("The configuration is called " + OTHER_FILE + ".",
                    "Rename it to " + ProjectConfig.FILE + ", which is the only name that is used.");
        }
        Path file = folder.resolve(ProjectConfig.FILE);
        return Files.exists(file, LinkOption.NOFOLLOW_LINKS)
                ? toConfig(StrictYaml.read(file, ProjectConfig.FILE, MAXIMUM_BYTES))
                : ProjectConfig.NONE;
    }

    private static ProjectConfig toConfig(StrictYaml root) throws ConfigException {
        Map<String, StrictYaml> keys = root.map(Set.of("version"), Set.of("exclude", "scan",
                "fail-on", "rules", "severity", "suppressions", "baseline"));
        keys.get("version").number(1, 1);
        List<CustomRule> rules = keys.containsKey("rules") ? rules(keys.get("rules")) : List.of();
        StrictYaml scan = keys.get("scan");
        return new ProjectConfig(true,
                keys.containsKey("exclude") ? exclusions(keys.get("exclude")) : PathExclusions.NONE,
                scan == null ? Optional.empty() : Optional.of(
                        scan.map(Set.of("max-file-size-mb"), Set.of()).get("max-file-size-mb")
                                .number(1, Settings.MAXIMUM_FILE_SIZE_MB)),
                keys.containsKey("fail-on")
                        ? Optional.of(choose(keys.get("fail-on"), Severity.values()))
                        : Optional.empty(),
                rules,
                keys.containsKey("severity") ? severities(keys.get("severity"), rules) : Map.of(),
                keys.containsKey("suppressions") ? suppressions(keys.get("suppressions"))
                        : List.of(),
                keys.containsKey("baseline") ? Optional.of(baseline(keys.get("baseline")))
                        : Optional.empty());
    }

    private static PathExclusions exclusions(StrictYaml value) throws ConfigException {
        Map<String, StrictYaml> keys = value.map(Set.of(), Set.of("files", "directories"));
        PathExclusions exclusions = PathExclusions.NONE;
        if (keys.containsKey("files")) {
            exclusions = exclusions.and(patterns(keys.get("files"), PathExclusions::ofFiles));
        }
        if (keys.containsKey("directories")) {
            exclusions = exclusions.and(
                    patterns(keys.get("directories"), PathExclusions::ofFolders));
        }
        return exclusions;
    }

    private static PathExclusions patterns(StrictYaml value,
            Function<List<String>, PathExclusions> kind) throws ConfigException {
        PathExclusions all = PathExclusions.NONE;
        for (StrictYaml item : value.list(MAXIMUM_PATTERNS)) {
            String pattern = item.text(MAXIMUM_TEXT);
            try {
                all = all.and(kind.apply(List.of(pattern)));
            } catch (IllegalArgumentException e) {
                throw item.error("this pattern cannot be used: " + e.getMessage() + ".");
            }
        }
        return all;
    }

    private static List<CustomRule> rules(StrictYaml value) throws ConfigException {
        List<CustomRule> rules = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (StrictYaml item : value.list(MAXIMUM_RULES)) {
            Map<String, StrictYaml> keys = item.map(
                    Set.of("id", "description", "type", "pattern"), Set.of());
            String id = keys.get("id").text(MAXIMUM_NAME);
            if (!RULE_ID.matcher(id).matches()) {
                throw keys.get("id").error("the identifier has to look like custom.my-rule, with "
                        + "small letters, digits and single hyphens.");
            }
            if (!used.add(id)) {
                throw keys.get("id").error("this identifier is used twice.");
            }
            CredentialType type = choose(keys.get("type"), CredentialType.values());
            String expression = keys.get("pattern").text(MAXIMUM_EXPRESSION);
            try {
                rules.add(new CustomRule(id, keys.get("description").text(MAXIMUM_TEXT), type,
                        expression));
            } catch (IllegalArgumentException e) {
                throw keys.get("pattern").error("this pattern cannot be used: " + e.getMessage()
                        + ".");
            }
        }
        return rules;
    }

    private static Map<String, Severity> severities(StrictYaml value, List<CustomRule> rules)
            throws ConfigException {
        Set<String> known = new HashSet<>(DetectionEngine.createDefault().descriptions().keySet());
        rules.forEach(rule -> known.add(rule.id()));
        Map<String, Severity> severities = new HashMap<>();
        for (Map.Entry<String, StrictYaml> entry : value.entries().entrySet()) {
            if (!known.contains(entry.getKey())) {
                throw entry.getValue().error("there is no rule with this identifier. Every "
                        + "finding shows the one of its rule.");
            }
            severities.put(entry.getKey(), choose(entry.getValue(), Severity.values()));
        }
        return severities;
    }

    private static List<Suppression> suppressions(StrictYaml value) throws ConfigException {
        List<Suppression> suppressions = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (StrictYaml item : value.list(MAXIMUM_SUPPRESSIONS)) {
            Map<String, StrictYaml> keys = item.map(Set.of("id", "reason"), Set.of("expires"));
            String id = findingId(keys.get("id"));
            if (!used.add(id)) {
                throw keys.get("id").error("this finding is suppressed twice.");
            }
            keys.get("reason").text(MAXIMUM_TEXT);
            suppressions.add(new Suppression(id, keys.containsKey("expires")
                    ? Optional.of(date(keys.get("expires"))) : Optional.empty(), item.line()));
        }
        return suppressions;
    }

    static String findingId(StrictYaml value) throws ConfigException {
        String id = value.text(MAXIMUM_NAME);
        if (!FINDING_ID.matcher(id).matches()) {
            throw value.error("expected the identifier of a finding, such as LL-3A9C21F04B7D.");
        }
        return id;
    }

    private static LocalDate date(StrictYaml value) throws ConfigException {
        try {
            return LocalDate.parse(value.text(MAXIMUM_NAME));
        } catch (DateTimeParseException e) {
            throw value.error("expected an existing date, such as 2027-06-30.");
        }
    }

    private static String baseline(StrictYaml value) throws ConfigException {
        String name = value.text(MAXIMUM_TEXT);
        if (!Baseline.isAllowed(name)) {
            throw value.error("the baseline has to be a .json file inside the project.");
        }
        return name;
    }

    /** Accepts the names that reports use, such as "api-key", and also "API_KEY". */
    private static <T extends Enum<T>> T choose(StrictYaml value, T[] choices)
            throws ConfigException {
        String name = value.text(MAXIMUM_NAME).toUpperCase(Locale.ROOT).replace('-', '_');
        List<String> names = new ArrayList<>();
        for (T choice : choices) {
            if (choice.name().equals(name)) {
                return choice;
            }
            names.add(choice.name().toLowerCase(Locale.ROOT).replace('_', '-'));
        }
        throw value.error("expected one of: " + String.join(", ", names) + ".");
    }
}
