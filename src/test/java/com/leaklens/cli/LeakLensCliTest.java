package com.leaklens.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.snakeyaml.engine.v2.api.LoadSettings;

import com.google.re2j.Pattern;

/**
 * Starts the command line as a program of its own, as a script would. Only the classes of LEAKLENS
 * are available to it, so this also shows that it needs neither JavaFX nor any other library, apart
 * from the two that read a configuration.
 */
class LeakLensCliTest {

    @TempDir
    private Path project;
    private List<Class<?>> libraries = List.of();

    @Test
    void endsWithTheDocumentedNumbers() throws Exception {
        Files.writeString(project.resolve("a.yml"), "a: b");
        assertEquals(0, run("scan", "."));
        assertEquals(0, run("version"));

        Files.writeString(project.resolve("a.yml"), "password: sunflower");
        assertEquals(1, run("scan", "--format", "json"));
        assertTrue(Files.readString(project.resolve("out")).startsWith("{"));

        assertEquals(2, run("scan", "--unknown"));
        assertTrue(Files.readString(project.resolve("err")).contains("Unknown option"));

        Files.writeString(project.resolve("b.yml"), "x".repeat(1_100_000));
        assertEquals(4, run("scan", "--max-file-size", "1"));
    }

    @Test
    void readsAConfiguration() throws Exception {
        libraries = List.of(LoadSettings.class, Pattern.class);
        Files.writeString(project.resolve("a.md"), "Our key is acme_1234.");
        Files.writeString(project.resolve(".leaklens.yml"), "version: 1\nrules: [{id: custom.acme, "
                + "description: x, type: password, pattern: '(?P<secret>acme_[0-9]+)'}]\n");
        assertEquals(1, run("scan"));
        assertEquals(0, run("config", "validate"));
        assertEquals(0, run("baseline"));

        Files.writeString(project.resolve(".leaklens.yml"), "version: 9\n");
        assertEquals(2, run("scan"));
        assertEquals(2, run("config", "validate"));
    }

    /** A script has to be able to tell a missing report from one without findings. */
    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "only Linux has a device that is always full")
    void failsIfTheOutputCannotBeWritten() throws Exception {
        assumeTrue(Files.exists(Path.of("/dev/full")));
        Files.writeString(project.resolve("a.yml"), "a: b");
        Process process = command("scan").redirectOutput(Path.of("/dev/full").toFile()).start();

        assertTrue(process.waitFor(60, TimeUnit.SECONDS));
        assertEquals(3, process.exitValue());
    }

    /** Java cannot send Ctrl+C to a program in Windows. Elsewhere, this has the same effect. */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void endsAsIncompleteIfItIsCancelled() throws Exception {
        Path large = Files.writeString(project.resolve("0.txt"), "word = other\n".repeat(380_000));
        for (int i = 1; i < 2_000; i++) {
            Files.createLink(project.resolve(i + ".txt"), large); // Uses no extra space.
        }
        Process process = command("scan").start();
        assertTrue(!process.waitFor(3, TimeUnit.SECONDS), "the scan is still running");

        process.destroy();

        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        assertEquals(4, process.exitValue());
        assertEquals("", Files.readString(project.resolve("out")));
        assertTrue(Files.readString(project.resolve("err")).contains("cancelled"));
    }

    private int run(String... arguments) throws Exception {
        Process process = command(arguments).start();
        assertTrue(process.waitFor(60, TimeUnit.SECONDS));
        return process.exitValue();
    }

    private static String placeOf(Class<?> type) throws Exception {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    }

    private ProcessBuilder command(String... arguments) throws Exception {
        StringBuilder classes = new StringBuilder(placeOf(LeakLensCli.class));
        for (Class<?> library : libraries) {
            classes.append(File.pathSeparator).append(placeOf(library));
        }
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", classes.toString(), LeakLensCli.class.getName()));
        command.addAll(List.of(arguments));
        return new ProcessBuilder(command).directory(project.toFile())
                .redirectOutput(project.resolve("out").toFile())
                .redirectError(project.resolve("err").toFile());
    }
}
