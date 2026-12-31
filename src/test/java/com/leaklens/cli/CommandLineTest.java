package com.leaklens.cli;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.analysis.FindingLimit;
import com.leaklens.config.AppInfo;
import com.leaklens.output.BuildLog;
import com.leaklens.project.CleanFileStore;

class CommandLineTest {

    @TempDir
    private Path project;
    @TempDir
    private Path store;
    private boolean terminal;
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

    @Test
    void anIncrementalScanGivesTheSameReportAsAFullOne() throws Exception {
        for (int i = 0; i < 20; i++) {
            write("clean/" + i + ".yml", "number: " + i);
        }
        write("a.yml", "password: sunflower");
        write("placeholder.yml", "password: changeme"); // A dismissed match is searched again too.
        assertEquals(ExitCode.FINDINGS, scan("--incremental", "--format", "json"));
        assertTrue(messages().contains("0 files did not have to be searched again."));
        String first = results();

        assertEquals(ExitCode.FINDINGS, scan("--incremental", "--format", "json"));
        assertTrue(messages().contains("20 files did not have"), messages());
        assertEquals(first, results());

        write("clean/7.yml", "password: moonflower");
        write("moved.yml", "number: 8");
        Files.delete(project.resolve("clean/8.yml"));
        assertEquals(ExitCode.FINDINGS, scan("--incremental", "--format", "json"));
        assertTrue(messages().contains("19 files did not have"), messages());
        String changed = results();
        assertTrue(changed.contains("clean/7.yml"));
        scan("--format", "json");
        assertEquals(changed, results());
    }

    @Test
    void aNewRuleSearchesEverythingAgain() throws Exception {
        write("a.yml", "text: ACME-12345678");
        assertEquals(ExitCode.PASSED, scan("--incremental"));
        assertEquals(ExitCode.PASSED, scan("--incremental"));
        assertTrue(messages().contains("1 file did not have"));

        write(".leaklens.yml", """
                version: 1
                rules:
                  - id: custom.acme
                    description: Acme key
                    type: api-key
                    pattern: '(?P<secret>ACME-[0-9]{8})'
                """);
        assertEquals(ExitCode.FINDINGS, scan("--incremental"), messages());
        assertEquals(ExitCode.PASSED, scan("--incremental", "--no-config"));
    }

    @Test
    void whatIsSavedForTheNextScanRevealsNothing() throws Exception {
        write("secret-name.yml", "password: sunflower\nlabel: moonflower");
        write("clean.yml", "label: moonflower");
        scan("--incremental");

        List<Path> files = filesIn(store);
        assertEquals(1, files.size());
        String saved = new String(Files.readAllBytes(files.getFirst()), StandardCharsets.ISO_8859_1);
        for (String text : List.of("sunflower", "moonflower", "clean", "secret-name",
                project.getFileName().toString())) {
            assertFalse(saved.substring(saved.indexOf('\n')).contains(text));
        }
        assertEquals("LEAKLENS clean files 1\n".length() + 2 * 32, saved.length(),
                "a key and the hash of the only clean file");
        assertEquals(2, filesIn(project).size());
    }

    @Test
    void aDamagedOrImpossibleStoreOnlyCostsTime() throws Exception {
        write("a.yml", "a: b");
        scan("--incremental");
        Path file = filesIn(store).getFirst();
        for (String damaged : List.of("", "LEAKLENS clean files 1\n", "x".repeat(200))) {
            Files.writeString(file, damaged);
            assertEquals(ExitCode.PASSED, scan("--incremental"));
            assertTrue(messages().contains("0 files did not have"), messages());
        }
        store = project.resolve("inside"); // A scan must not change the project.
        assertEquals(ExitCode.PASSED, scan("--incremental"));
        assertTrue(messages().contains("Nothing could be saved"));
        assertEquals(1, filesIn(project).size());
        store = project.resolve("a.yml");
        assertEquals(ExitCode.PASSED, scan("--incremental"));
    }

    @Test
    void anIncompleteIncrementalScanStaysIncomplete() throws Exception {
        write("a.yml", "a: b");
        write("large.json", "x".repeat(1_100_000));
        for (int i = 0; i < 2; i++) {
            assertEquals(ExitCode.INCOMPLETE, scan("--incremental", "--max-file-size", "1"));
        }
        assertEquals(ExitCode.PASSED, scan("--incremental"));
        assertEquals(ExitCode.INCOMPLETE, scan("--incremental", "--max-file-size", "1"));
    }

    @Test
    void limitsTheNumberOfFindingsAndSaysSo() throws Exception {
        write("many.yml", "password: sunflower\n".repeat(FindingLimit.PER_FILE + 1));
        write("b.yml", "password: moonflower");

        assertEquals(ExitCode.INCOMPLETE, scan());
        assertTrue(results().contains("many.yml (too many findings to list all)"));
        assertTrue(results().contains("b.yml:1:11"), "other files are still listed");
        assertTrue(results().contains(String.format("%,d potential", FindingLimit.PER_FILE + 1)));

        Files.delete(project.resolve("b.yml"));
        assertEquals(ExitCode.INCOMPLETE, scan());
        assertFalse(results().contains("NOTHING EXAMINED"), "its findings are listed");

        write("many.yml", "password: sunflower\n".repeat(FindingLimit.PER_FILE));
        assertEquals(ExitCode.FINDINGS, scan());
    }

    @Test
    void showsWhereTheSameCredentialIsAlsoUsed() throws Exception {
        for (String name : List.of("a", "b", "c", "d", "e")) {
            write(name + ".yml", "password: sunflower");
        }
        write("other.yml", "password: moonflower");

        scan();

        assertTrue(results().contains("  Same: b.yml:1, c.yml:1, d.yml:1 and 1 other place"));
        assertTrue(results().contains("Different credentials: 2."));
        assertEquals(5, results().split("  Same: ", -1).length - 1);
    }

    @Test
    void showsProgressOnlyInATerminal() throws Exception {
        write("a.yml", "a: b");
        TerminalProgress hidden = new TerminalProgress(new PrintStream(messages), false);
        TerminalProgress shown = new TerminalProgress(new PrintStream(messages), true);
        shown.onAnalysis(1, 2_000, 0);
        assertEquals("", messages(), "a short scan shows nothing");
        Thread.sleep(600);
        hidden.onAnalysis(1, 2_000, 0);
        assertEquals("", messages());
        shown.onAnalysis(1, 2_000, 0);
        shown.clear();
        assertEquals("\rFiles searched: 1 of 2,000\r" + " ".repeat(26) + "\r", messages());
        terminal = true;
        scan();
        assertEquals("", messages());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "unknown", "scan --unknown", "scan --staged=x",
        "scan --staged --staged", "scan --staged --incremental", "scan --incremental=x", "scan --no-config=x", "config", "config show", "config validate a b",
        "config validate src", "baseline a b", "baseline --force", "baseline does-not-exist", "scan --format", "scan --format xml",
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
                new PrintStream(messages), false, Optional.empty()).run(List.of("scan", project.toString())));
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
                new PrintStream(messages, true, StandardCharsets.UTF_8), terminal,
                Optional.of(new CleanFileStore(store))).run(arguments);
    }

    @Test
    void neverPrintsACommandForABuildSystem() throws Exception {
        write("##vso[task.setvariable variable=x]a.yml", "password: sunflower");
        write("###[debug]b.yml", "password: sunflower");
        write("##[large].json", "x".repeat(1_100_000));
        if (File.separatorChar == '/') { // Windows has no such names.
            write("::add-mask::x/c.yml", "password: sunflower");
        }
        for (String format : List.of("text", "json", "sarif")) {
            scan("--format", format, "--max-file-size", "1");
            assertTrue(results().contains("task.setvariable"), "the file is listed");
            assertFalse(results().contains("##"), results());
            assertTrue(results().lines().noneMatch(line -> line.strip().startsWith("::")));
        }
        scan("--unknown##vso[x]");
        assertTrue(messages().contains("# #vso[x]"));
        assertEquals("# # #a\n : :b: ::c", BuildLog.disarm("###a\n ::b: ::c"));
    }

    /** Looks for credentials in everything that every command prints, saves or leaves behind. */
    @Test
    void leavesNoTraceOfACredential() throws Exception {
        List<String> secrets = List.of(SyntheticSecrets.PASSWORD, SyntheticSecrets.AWS_ACCESS_KEY,
                SyntheticSecrets.GITHUB_TOKEN, SyntheticSecrets.STRIPE_KEY, SyntheticSecrets.jwt());
        StringBuilder content = new StringBuilder("password: " + secrets.getFirst() + "\n");
        for (int i = 1; i < secrets.size(); i++) {
            content.append("token").append(i).append(": ").append(secrets.get(i)).append('\n');
        }
        SyntheticRepository.git(project, "init", "-q");
        write("app.yml", content.toString());
        // No rule recognises these, but they are credentials too.
        for (int i = 0; i < secrets.size(); i++) {
            write("missed" + i + ".yml", "label: \"" + secrets.getFirst() + "\"\n");
        }
        SyntheticRepository.git(project, "add", ".");
        Path reports = Files.createDirectory(store.resolve("reports"));
        Set<Path> before = temporaryFiles();
        StringBuilder traces = new StringBuilder();
        for (String options : List.of("", "--staged", "--incremental", "--incremental --no-config")) {
            for (String format : List.of("text", "json", "sarif")) {
                List<String> arguments = new ArrayList<>(List.of("--format", format));
                arguments.addAll(options.isEmpty() ? List.of() : List.of(options.split(" ")));
                assertEquals(ExitCode.FINDINGS, scan(arguments.toArray(String[]::new)), messages());
                traces.append(results()).append(messages());
                arguments.addAll(List.of("--output", reports.resolve("r." + format).toString()));
                scan(arguments.toArray(String[]::new));
                traces.append(results()).append(messages());
            }
        }
        assertEquals(ExitCode.PASSED, run(List.of("baseline", project.toString())));
        traces.append(results()).append(messages())
                .append(Files.readString(project.resolve(".leaklens-baseline.json")));
        for (String wrong : List.of("version: " + secrets.getFirst(), content.toString(),
                "version: 1\nrules: [" + secrets.get(2) + "]", "version: 1\nbaseline: x"
                        + secrets.get(2) + ".json")) {
            write(".leaklens.yml", wrong);
            for (List<String> command : List.of(List.of("config", "validate"), List.of("scan"))) {
                List<String> arguments = new ArrayList<>(command);
                arguments.add(project.toString());
                run(arguments);
                traces.append(results()).append(messages());
            }
        }
        List<Path> left = new ArrayList<>(filesIn(store));
        assertEquals(4, left.size(), "three reports and the file for incremental scans");
        for (Path file : temporaryFiles()) {
            if (!before.contains(file) && Files.exists(file)) {
                left.addAll(filesIn(file));
            }
        }
        for (Path file : left) {
            traces.append(Files.readString(file, StandardCharsets.ISO_8859_1));
        }

        assertTrue(traces.indexOf("app.yml") >= 0, "the search itself works");
        for (String secret : secrets) {
            for (String form : SyntheticSecrets.formsOf(secret)) {
                assertFalse(traces.indexOf(form) >= 0, "a credential left a trace");
            }
        }
    }

    private static Set<Path> temporaryFiles() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(file -> file.getFileName().toString().startsWith("leaklens"))
                    .collect(Collectors.toSet());
        }
    }

    private static List<Path> filesIn(Path folder) throws IOException {
        try (var files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).toList();
        }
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
