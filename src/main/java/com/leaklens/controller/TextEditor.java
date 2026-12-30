package com.leaklens.controller;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Opens a file of a scanned project as text.
 *
 * <p>Windows would run a script if it was asked to open it, so the file is only ever given to a
 * known editor.
 */
final class TextEditor {

    private static final String CODE = "Microsoft VS Code\\Code.exe";

    private TextEditor() {
    }

    /**
     * Shows a line in Visual Studio Code if it is installed, and otherwise the file in Notepad.
     * Other systems show the folder.
     *
     * @param folder real path of the project
     * @param path   path inside of it, with "/" between the names
     */
    static Path open(Path folder, String path, int line, int column) throws IOException {
        Path file = find(folder, path);
        if (File.separatorChar != '\\') {
            return ExternalFiles.open(file.getParent());
        }
        List<String> command = command(file.toString(), line, column, System.getenv(),
                program -> Files.isRegularFile(Path.of(program)));
        new ProcessBuilder(command).directory(Path.of(command.getFirst()).getParent().toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        return file;
    }

    /** Makes sure that the path is still a file in the project, and not a link out of it. */
    static Path find(Path folder, String path) throws IOException {
        Path file = folder.resolve(path).normalize();
        if (!file.startsWith(folder) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                || !file.toRealPath().startsWith(folder.toRealPath())) {
            throw new NoSuchFileException(path);
        }
        return file;
    }

    /** @param exists whether there is such a program */
    static List<String> command(String file, int line, int column, Map<String, String> environment,
            Predicate<String> exists) {
        List<String> places = new ArrayList<>();
        if (environment.get("LOCALAPPDATA") != null) {
            places.add(environment.get("LOCALAPPDATA") + "\\Programs\\" + CODE);
        }
        if (environment.get("ProgramFiles") != null) {
            places.add(environment.get("ProgramFiles") + "\\" + CODE);
        }
        for (String place : places) {
            if (exists.test(place)) {
                return List.of(place, "--goto", file + ":" + line + ":" + Math.max(1, column));
            }
        }
        return List.of(environment.getOrDefault("SystemRoot", "C:\\Windows")
                + "\\System32\\notepad.exe", file);
    }
}
