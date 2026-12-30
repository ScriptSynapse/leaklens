package com.leaklens.cli;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.config.AppInfo;

class CommandLineTest {

    @TempDir
    private Path project;
    private final ByteArrayOutputStream results = new ByteArrayOutputStream();
    private final ByteArrayOutputStream messages = new ByteArrayOutputStream();

    @Test
    void failsOnlyFromTheChosenSeverity() throws Exception {
        write("a.yml", "password: sunflower"); // Medium

        assertEquals(ExitCode.FINDINGS, scan());
        assertEquals(ExitCode.FINDINGS, scan("--fail-on", "low"));
        assertEquals(ExitCode.PASSED, scan("--fail-on=CRITICAL"));
        assertTrue(results().contains("1 potential credential found, 0 of severity critical"));
    }

    @Test
    void anIncompleteScanNeverPassesOrCountsAsFindings() throws Exception {
        write("large.json", "x".repeat(1_100_000));
        write("a.yml", "a: b");
        assertEquals(ExitCode.PASSED, scan());
        assertEquals(ExitCode.INCOMPLETE, scan("--max-file-size", "1"));
        assertFalse(results().contains("No potential credentials found."));
        assertTrue(results().contains("INCOMPLETE"));

        write("a.yml", "password: sunflower");
        assertEquals(ExitCode.INCOMPLETE, scan("--max-file-size", "1"));
        assertTrue(results().contains("1 potential credential found"));

        assertEquals(ExitCode.FINDINGS, scan("--max-file-size", "1", "--exclude", "large.json"));
    }

    @Test
    void aFolderWithoutKnownFilesDoesNotPass() throws Exception {
        write("a.unknown", "password: sunflower");

        assertEquals(ExitCode.INCOMPLETE, scan());
        assertTrue(results().contains("NOTHING EXAMINED"));
    }

    @Test
    void leavesOutWhatTheUserExcludes() throws Exception {
        write("a.yml", "a: b");
        write("docs/b.yml", "password: sunflower");
        write("docs/deep/c.yml", "password: sunflower");
        assertEquals(ExitCode.FINDINGS, scan("--exclude", "docs/*.yml"));
        assertEquals(ExitCode.PASSED, scan("--exclude", "docs/*.yml", "--exclude", "docs\\deep"));
        assertTrue(results().contains("excluded by a pattern (2)"));
        assertEquals(ExitCode.PASSED, scan("--exclude", "docs"));
        assertEquals(ExitCode.INCOMPLETE, scan("--exclude", "*.yml"), "nothing is left");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "unknown", "scan --unknown", "scan --staged=x",
        "scan --staged --staged", "scan --no-config=x", "config", "config show", "config validate a b",
        "config validate", "baseline a b", "baseline --force", "baseline does-not-exist", "scan --format", "scan --format xml",
        "scan --format --output", "scan --fail-on none", "scan --format json --format sarif",
        "scan --exclude **", "scan --exclude ../x", "scan --max-file-size 0", "scan --max-file-size 21",
        "scan --max-file-size x", "scan a b", "scan does-not-exist", "scan pom.xml",
        "scan --output src", "scan --output does-not-exist/report.json", "version now", "scan -x"})
    void refusesInvalidUseWithoutPrintingAReport(String command) {
        List<String> arguments = command.isEmpty() ? List.of() : List.of(command.split(" "));

        assertEquals(ExitCode.INVALID_USE, run(arguments));
        assertEquals("", results());
        assertTrue(messages().startsWith("leaklens: "));
    }

    @Test
    void showsItsVersionAndHelp() {
        assertEquals(ExitCode.PASSED, run(List.of("version")));
        assertEquals("LEAKLENS " + AppInfo.version() + "\n", results());
        for (List<String> command : List.of(List.of("help"), List.of("--help"),
                List.of("scan", "--help"))) {
            assertEquals(ExitCode.PASSED, run(command));
            for (ExitCode code : ExitCode.values()) {
                assertTrue(results().contains("  " + code.number() + "  "));
            }
        }
        assertEquals("", messages());
    }

    @Test
    void savesAReportAndReplacesTheOldOne() throws Exception {
        write("a.yml", "password: sunflower");
        Path folder = Files.createDirectory(project.resolve("build"));
        Path file = folder.resolve("report.json");
        Files.writeString(file, "old");

        assertEquals(ExitCode.FINDINGS, scan("--format", "json", "--output", file.toString()));

        assertEquals("", results());
        assertTrue(Files.readString(file).startsWith("{"));
        try (var files = Files.list(folder)) {
            assertEquals(1, files.count(), "no temporary file is left");
        }
    }

    @Test
    void saysWhenTheReportCannotBeWritten() throws Exception {
        write("a.yml", "a: b");
        OutputStream closed = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("closed");
            }
        };

        assertEquals(ExitCode.FAILED, new CommandLine(closed, StandardCharsets.UTF_8,
                new PrintStream(messages)).run(List.of("scan", project.toString())));
        assertTrue(messages().contains("could not be written"));
    }

    @Test
    void theCommandLineTakesPrecedenceOverTheConfiguration() throws Exception {
        write("a.yml", "password: sunflower"); // Medium
        write("b.yml", "x".repeat(1_100_000));
        write(".leaklens.yml", "version: 1\nfail-on: critical\nscan: {max-file-size-mb: 1}\n");
        assertEquals(ExitCode.INCOMPLETE, scan());
        assertEquals(ExitCode.PASSED, scan("--max-file-size", "2"));
        assertTrue(results().contains("Configuration: .leaklens.yml"));
        assertEquals(ExitCode.FINDINGS, scan("--max-file-size", "2", "--fail-on", "medium"));
        assertEquals(ExitCode.FINDINGS, scan("--no-config"));
        assertFalse(results().contains("Configuration:"));

        write(".leaklens.yml", "version: 1\nfail_on: critical\n");
        assertEquals(ExitCode.INVALID_USE, scan());
        assertEquals("", results());
        assertTrue(messages().contains(".leaklens.yml, line 2"));
        assertEquals(ExitCode.INVALID_USE, run(List.of("config", "validate", project.toString())));
    }

    @Test
    void acceptsOldFindingsOnRequest() throws Exception {
        write("a.yml", "password: " + SyntheticSecrets.PASSWORD);
        assertEquals(ExitCode.PASSED, run(List.of("baseline", project.toString())));
        assertTrue(results().contains("now has 1 finding. Added: 1, removed: 0."));
        assertTrue(results().contains("baseline: .leaklens-baseline.json"));
        assertEquals(ExitCode.FINDINGS, scan(), "it is not used without a configuration");

        write(".leaklens.yml", "version: 1\nbaseline: .leaklens-baseline.json\n");
        for (String format : List.of("text", "json", "sarif")) {
            assertEquals(ExitCode.PASSED, scan("--format", format));
            assertTrue(results().contains(switch (format) {
                case "text" -> "0 suppressed, 1 in the baseline";
                default -> "\"inBaseline\": 1";
            }));
            assertFalse(results().contains("No potential credentials found"),
                    "the old finding is still there");
        }
        assertEquals(ExitCode.PASSED, run(List.of("config", "validate", project.toString())));
        assertTrue(results().contains("Baseline: 1 finding"));

        write("b.yml", "password: " + SyntheticSecrets.PASSWORD);
        assertEquals(ExitCode.FINDINGS, scan());
        assertEquals(ExitCode.PASSED, run(List.of("baseline", project.toString())));
        assertTrue(results().contains("now has 2 findings. Added: 1, removed: 0."));

        write("large.yml", "x".repeat(5_300_000));
        byte[] before = Files.readAllBytes(project.resolve(".leaklens-baseline.json"));
        assertEquals(ExitCode.INCOMPLETE, run(List.of("baseline", project.toString())));
        assertArrayEquals(before, Files.readAllBytes(project.resolve(".leaklens-baseline.json")));
    }

    /** The name comes from the project, which could name any of its files. */
    @Test
    void neverReplacesAnotherFileWithABaseline() throws Exception {
        write("package.json", "{\"name\": \"x\"}");
        write(".leaklens.yml", "version: 1\nbaseline: package.json\n");

        assertEquals(ExitCode.INVALID_USE, run(List.of("baseline", project.toString())));

        assertEquals("{\"name\": \"x\"}", Files.readString(project.resolve("package.json")));
    }

    @Test
    void aBaselineLeavesOutWhatSomeoneWantedToDecideAgain() throws Exception {
        write("a.yml", "password: sunflower");
        scan();
        String id = results().replaceAll("(?s).*(LL-[0-9A-F]{12}).*", "$1");
        write(".leaklens.yml", "version: 1\nbaseline: base.json\nsuppressions:\n- id: " + id
                + "\n  reason: Test\n  expires: 2020-01-01\n");

        assertEquals(ExitCode.PASSED, run(List.of("baseline", project.toString())));

        assertTrue(results().contains("Left out because their suppression expired: 1."));
        assertEquals(ExitCode.FINDINGS, scan());
        assertTrue(results().contains("expired on 2020-01-01"));
    }

    @Test
    void checksStagedChangesInEveryFormat() throws Exception {
        assertEquals(ExitCode.FAILED, scan("--staged"));
        assertTrue(messages().contains("top folder of a Git repository"));

        SyntheticRepository.git(project, "init", "-q");
        assertEquals(ExitCode.PASSED, scan("--staged"));
        assertTrue(results().contains("No staged file has to be searched."));

        write("a.yml", "password: " + SyntheticSecrets.PASSWORD);
        SyntheticRepository.git(project, "add", ".");
        for (String format : List.of("text", "json", "sarif")) {
            assertEquals(ExitCode.FINDINGS, scan("--staged", "--format", format));
            assertTrue(results().contains("a.yml"));
            assertFalse(results().contains(SyntheticSecrets.PASSWORD));
        }
        assertEquals(ExitCode.PASSED, scan("--staged", "--fail-on", "critical"));
    }

    @Test
    void canBeCancelled() throws Exception {
        write("a.yml", "password: sunflower");
        Thread.currentThread().interrupt();
        try {
            assertEquals(ExitCode.INCOMPLETE, scan());
        } finally {
            Thread.interrupted();
        }
        assertEquals("", results());
        assertTrue(messages().contains("cancelled"));
    }

    @Test
    void neverShowsACredentialEvenInAFileName() throws Exception {
        List<String> secrets = List.of(SyntheticSecrets.PASSWORD, SyntheticSecrets.AWS_ACCESS_KEY,
                SyntheticSecrets.GITHUB_TOKEN, SyntheticSecrets.STRIPE_KEY, SyntheticSecrets.jwt());
        StringBuilder content = new StringBuilder("password: " + secrets.getFirst() + "\n");
        for (String secret : secrets.subList(1, secrets.size())) {
            content.append("key").append(content.length()).append(": ").append(secret).append('\n');
        }
        write(SyntheticSecrets.GITHUB_TOKEN + "/a.yml", content.toString());
        write(SyntheticSecrets.AWS_ACCESS_KEY + ".json", "x".repeat(1_100_000));

        StringBuilder everything = new StringBuilder();
        for (String format : List.of("text", "json", "sarif")) {
            assertEquals(ExitCode.INCOMPLETE, scan("--format", format, "--max-file-size", "1"));
            everything.append(results()).append(messages());
        }

        assertTrue(everything.toString().contains("a.yml"), "the search itself works");
        for (String secret : secrets) {
            assertFalse(everything.toString().contains(secret), "a credential was shown");
        }
    }

    private ExitCode scan(String... options) {
        List<String> arguments = new ArrayList<>(List.of("scan", project.toString()));
        arguments.addAll(List.of(options));
        return run(arguments);
    }

    private ExitCode run(List<String> arguments) {
        results.reset();
        messages.reset();
        return new CommandLine(results, StandardCharsets.UTF_8,
                new PrintStream(messages, true, StandardCharsets.UTF_8)).run(arguments);
    }

    private String results() {
        return results.toString(StandardCharsets.UTF_8);
    }

    private String messages() {
        return messages.toString(StandardCharsets.UTF_8);
    }

    private void write(String relativePath, String content) throws IOException {
        Path file = project.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
