package com.leaklens.git;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Finds the installed Git program.
 *
 * <p>Windows can look for programs in the current folder first. A scanned project could contain
 * its own "git.exe", so Git is only ever started by its full path.
 */
public final class GitProgram {

    private GitProgram() {
    }

    /** @param project folder that must not supply the program */
    public static Optional<Path> find(Path project) {
        return find(project, System.getenv());
    }

    static Optional<Path> find(Path project, Map<String, String> environment) {
        boolean windows = File.separatorChar == '\\';
        List<String> folders = new ArrayList<>();
        environment.forEach((name, value) -> {
            // Windows writes this name as "Path".
            if (name.equalsIgnoreCase("PATH")) {
                folders.addAll(List.of(value.split(Pattern.quote(File.pathSeparator))));
            }
        });
        if (windows && environment.get("ProgramFiles") != null) {
            folders.add(environment.get("ProgramFiles") + "\\Git\\cmd");
        }
        for (String folder : folders) {
            Optional<Path> program = check(folder.replace("\"", "").strip(),
                    windows ? "git.exe" : "git", project);
            if (program.isPresent()) {
                return program;
            }
        }
        return Optional.empty();
    }

    private static Optional<Path> check(String folder, String name, Path project) {
        try {
            Path program = Path.of(folder, name);
            // A relative entry would depend on the current folder.
            return program.isAbsolute() && Files.isRegularFile(program)
                    && !program.normalize().startsWith(project) ? Optional.of(program)
                    : Optional.empty();
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
    }
}
