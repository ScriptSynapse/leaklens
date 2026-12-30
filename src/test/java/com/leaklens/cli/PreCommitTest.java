package com.leaklens.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticSecrets;

/** Makes real commits with the hook that is part of the download. */
class PreCommitTest {

    private static final String SECRET = "password: " + SyntheticSecrets.PASSWORD + "\n";

    @TempDir
    private Path folder;
    private Path project;
    private String output;

    @BeforeEach
    void createRepository() throws Exception {
        project = Files.createDirectory(folder.resolve("my project"));
        Path commands = Files.createDirectory(folder.resolve("commands"));
        String classes = Path.of(LeakLensCli.class.getProtectionDomain().getCodeSource()
                .getLocation().toURI()).toString().replace('\\', '/');
        String java = System.getProperty("java.home").replace('\\', '/') + "/bin/java";
        Path command = Files.writeString(commands.resolve("leaklens"), "#!/bin/sh\nexec \"" + java
                + "\" -cp \"" + classes + "\" " + LeakLensCli.class.getName() + " \"$@\"\n");
        command.toFile().setExecutable(true);
        assertEquals(0, git("init", "-q", "-b", "main"));
        write("a.yml", "a: b\n");
        write("b.yml", "a: b\n");
        assertEquals(0, git("add", "."));
        assertEquals(0, git("commit", "-q", "-m", "first"));
        Path hook = project.resolve(".git/hooks/pre-commit");
        Files.createDirectories(hook.getParent());
        Files.copy(Path.of("packaging/cli/pre-commit"), hook);
        hook.toFile().setExecutable(true);
    }

    @Test
    void stopsACommitThatAddsACredential() throws Exception {
        write("a.yml", SECRET);
        git("add", ".");

        assertEquals(1, git("commit", "-m", "x"));

        assertTrue(output.contains("a.yml:1:11"), output);
        assertTrue(output.contains("1 new potential credential found"));
        assertTrue(output.contains("stopped by LEAKLENS"));
        assertFalse(output.contains(SyntheticSecrets.PASSWORD));
        assertEquals(1, commits());

        write("a.yml", "a: c\n");
        git("add", ".");
        assertEquals(0, git("commit", "-m", "x"));
        assertEquals(2, commits());
    }

    /** For these, Git uses a temporary index that differs from the usual one. */
    @Test
    void checksCommitsOfSelectedFiles() throws Exception {
        write("a.yml", SECRET);
        assertEquals(1, git("commit", "-a", "-m", "x"), "not staged before");
        assertEquals(1, git("commit", "-m", "x", "a.yml"));

        write("b.yml", "a: c\n");
        git("add", "a.yml");
        assertEquals(0, git("commit", "-m", "x", "b.yml"), "a.yml is staged, but not committed");
        assertEquals(1, git("commit", "-m", "x"));
        assertEquals(2, commits());
    }

    @Test
    void worksInALinkedWorktree() throws Exception {
        assertEquals(0, git("worktree", "add", "-q", "../linked", "-b", "linked"));
        project = folder.resolve("linked");
        write("a.yml", SECRET);
        assertEquals(1, git("commit", "-a", "-m", "x"));
        write("a.yml", "a: c\n");
        assertEquals(0, git("commit", "-a", "-m", "x"));
    }

    @Test
    void stopsTheCommitIfNotEverythingCouldBeChecked() throws Exception {
        write("large.yml", "x".repeat(5_500_000));
        git("add", ".");
        assertEquals(1, git("commit", "-m", "x"));
        assertTrue(output.contains("INCOMPLETE"), output);

        Files.delete(folder.resolve("commands/leaklens"));
        git("reset", "-q");
        assertEquals(1, git("commit", "--allow-empty", "-m", "x"));
        assertTrue(output.contains("not in PATH"), output);
    }

    private int commits() throws Exception {
        assertEquals(0, git("rev-list", "--count", "HEAD"));
        return Integer.parseInt(output.strip());
    }

    private void write(String name, String content) throws Exception {
        Files.writeString(project.resolve(name), content);
    }

    private int git(String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git", "-c", "core.autocrlf=false",
                "-c", "user.name=T", "-c", "user.email=t@example.invalid"));
        command.addAll(List.of(arguments));
        Path file = folder.resolve("output");
        ProcessBuilder builder = new ProcessBuilder(command).directory(project.toFile())
                .redirectErrorStream(true).redirectOutput(file.toFile());
        Map<String, String> environment = builder.environment();
        String path = environment.keySet().stream().filter("PATH"::equalsIgnoreCase)
                .findFirst().orElseThrow();
        environment.put(path, folder.resolve("commands") + File.pathSeparator
                + environment.get(path));
        environment.put("GIT_CONFIG_NOSYSTEM", "1");
        environment.put("GIT_CONFIG_GLOBAL", File.separatorChar == '\\' ? "NUL" : "/dev/null");
        Process process = builder.start();
        assertTrue(process.waitFor(60, TimeUnit.SECONDS));
        output = Files.readString(file);
        return process.exitValue();
    }
}
