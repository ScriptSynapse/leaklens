package com.leaklens.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class TextEditorTest {

    private static final Map<String, String> WINDOWS = Map.of("LOCALAPPDATA", "C:\\Users\\a b\\Local",
            "ProgramFiles", "C:\\Program Files", "SystemRoot", "C:\\Windows");

    @TempDir
    private Path folder;

    /** Windows would run a script like this one if it was asked to open it. */
    @Test
    void alwaysStartsAnEditorAndNeverTheFile() {
        assertEquals(List.of("C:\\Windows\\System32\\notepad.exe", "C:\\x\\run.bat"),
                TextEditor.command("C:\\x\\run.bat", 3, 5, WINDOWS, program -> false));
        assertEquals(List.of("C:\\Program Files\\Microsoft VS Code\\Code.exe", "--goto",
                "C:\\x\\run.bat:3:1"), TextEditor.command("C:\\x\\run.bat", 3, 0, WINDOWS,
                        program -> program.startsWith("C:\\Program")));
        assertEquals("C:\\Users\\a b\\Local\\Programs\\Microsoft VS Code\\Code.exe",
                TextEditor.command("a", 1, 1, WINDOWS, program -> true).getFirst());
        assertEquals("C:\\Windows\\System32\\notepad.exe",
                TextEditor.command("a", 1, 1, Map.of(), program -> true).getFirst());
    }

    @Test
    void refusesWhatIsNotAFileInTheProject() throws Exception {
        Path project = Files.createDirectory(folder.resolve("project"));
        Files.writeString(folder.resolve("other.txt"), "x");
        Files.writeString(project.resolve("a.txt"), "x");
        assertEquals(project.resolve("a.txt"), TextEditor.find(project, "a.txt"));
        for (String path : List.of("../other.txt", "missing.txt", ".", "",
                folder.resolve("other.txt").toString())) {
            assertThrows(IOException.class, () -> TextEditor.find(project, path), path);
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "links need special rights there")
    void doesNotFollowLinks() throws Exception {
        Path project = Files.createDirectory(folder.resolve("project"));
        Files.writeString(folder.resolve("other.txt"), "x");
        Files.createSymbolicLink(project.resolve("file.txt"), folder.resolve("other.txt"));
        Files.createSymbolicLink(project.resolve("folder"), folder);
        for (String path : List.of("file.txt", "folder/other.txt")) {
            assertThrows(IOException.class, () -> TextEditor.find(project, path));
        }
    }
}
