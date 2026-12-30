package com.leaklens.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.leaklens.exception.ConfigException;

/**
 * The findings that a project had when it started to use LEAKLENS. They are not counted, so that
 * only new ones stop a commit or a build.
 *
 * @param entries the findings, which say nothing about the credentials
 */
public record Baseline(List<Entry> entries) {

    /**
     * One finding.
     *
     * @param id   identifier of the finding
     * @param rule rule that reported it
     * @param path file it was in, as reports show it. Do not open it, because anyone who can change
     *             the project can choose it
     */
    public record Entry(String id, String rule, String path) {
    }

    public static final String DEFAULT_FILE = ".leaklens-baseline.json";
    public static final int VERSION = 1;

    private static final int MAXIMUM_BYTES = 20 * 1024 * 1024;
    private static final int MAXIMUM_FINDINGS = 100_000;
    private static final int MAXIMUM_TEXT = 40_000;

    public Baseline {
        entries = List.copyOf(entries);
    }

    public Set<String> findingIds() {
        return entries.stream().map(Entry::id).collect(Collectors.toSet());
    }

    /** Whether a name from the configuration stays inside the project and outside of .git. */
    static boolean isAllowed(String name) {
        try {
            Path path = Path.of(name.replace('\\', '/'));
            return name.endsWith(".json") && !path.isAbsolute() && path.getRoot() == null
                    && Arrays.stream(name.split("[/\\\\]")).noneMatch(
                            part -> part.equals("..") || part.equalsIgnoreCase(".git"));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    /**
     * Finds the place of the file.
     *
     * @param folder real path of the project
     */
    public static Path locate(Path folder, String name) throws ConfigException {
        Path file = folder.resolve(name.replace('\\', '/')).normalize();
        try {
            // A folder on the way could be a link that leads out of the project.
            if (Files.isDirectory(file.getParent())
                    && file.getParent().toRealPath().startsWith(folder)) {
                return file;
            }
        } catch (IOException e) {
            // Reported below.
        }
        throw new ConfigException("The folder of the baseline does not exist or is a link.",
                "Create the folder, or change \"baseline\" in " + ProjectConfig.FILE + ".");
    }

    /** Returns nothing if there is no such file. */
    public static Optional<Baseline> read(Path file) throws ConfigException {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        Map<String, StrictYaml> keys = StrictYaml.read(file, "The baseline", MAXIMUM_BYTES)
                .map(Set.of("version", "findings"), Set.of());
        keys.get("version").number(VERSION, VERSION);
        List<Entry> entries = new ArrayList<>();
        for (StrictYaml item : keys.get("findings").list(MAXIMUM_FINDINGS)) {
            Map<String, StrictYaml> finding = item.map(Set.of("id", "rule", "path"), Set.of());
            entries.add(new Entry(ConfigReader.findingId(finding.get("id")),
                    finding.get("rule").text(MAXIMUM_TEXT), finding.get("path").text(MAXIMUM_TEXT)));
        }
        return Optional.of(new Baseline(entries));
    }
}
