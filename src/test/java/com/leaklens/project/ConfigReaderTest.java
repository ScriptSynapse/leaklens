package com.leaklens.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.exception.ConfigException;
import com.leaklens.model.Severity;

class ConfigReaderTest {

    private static final String COMPLETE = """
            version: 1
            exclude:
              files: ["docs/generated/*.json"]
              directories: ["third-party"]
            scan:
              max-file-size-mb: 7
            fail-on: high
            rules:
              - id: custom.acme-token
                description: Token of the Acme test service
                type: API_KEY
                pattern: "(?P<secret>acme_[a-z0-9]{32})"
            severity:
              high-entropy: low
              custom.acme-token: critical
            suppressions:
              - id: LL-3A9C21F04B7D
                reason: Example value from the public manual
                expires: 2027-06-30
              - {id: LL-000000000000, reason: "Another one"}
            baseline: .leaklens-baseline.json
            """;

    @TempDir
    private Path folder;

    @Test
    void readsEveryKey() throws Exception {
        ProjectConfig config = read(COMPLETE);

        assertTrue(config.present());
        assertTrue(config.exclusions().matchesFile("docs/generated/a.json"));
        assertTrue(config.exclusions().matchesFolder("web/third-party"));
        assertFalse(config.exclusions().matchesFile("third-party"), "only a folder is excluded");
        assertFalse(config.exclusions().matchesFolder("docs/generated/a.json"));
        assertEquals(Optional.of(7), config.maxFileSizeMb());
        assertEquals(Optional.of(Severity.HIGH), config.failOn());
        assertEquals("custom.acme-token", config.rules().getFirst().id());
        assertEquals(Map.of("high-entropy", Severity.LOW, "custom.acme-token", Severity.CRITICAL),
                config.severities());
        assertEquals(new Suppression("LL-3A9C21F04B7D", Optional.of(LocalDate.of(2027, 6, 30)), 17),
                config.suppressions().getFirst());
        assertEquals(Optional.empty(), config.suppressions().getLast().expires());
        assertEquals(Optional.of(".leaklens-baseline.json"), config.baseline());
        assertEquals(ProjectConfig.NONE, ConfigReader.read(Files.createDirectory(
                folder.resolve("empty"))));
    }

    @Test
    void readsFilesFromWindowsTools() throws Exception {
        String text = "version: 1\r\nfail-on: low\r\n";
        for (var charset : java.util.List.of(StandardCharsets.UTF_8, StandardCharsets.UTF_16LE)) {
            Files.write(folder.resolve(".leaklens.yml"), ("\uFEFF" + text).getBytes(charset));
            assertEquals(Optional.of(Severity.LOW), ConfigReader.read(folder).failOn());
        }
    }

    /** The first column is the line that the message has to name. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 | fail-on: high",
        "1 | version: 2",
        "1 | version: '1'",
        "1 | version: 1.0",
        "1 | - version",
        "1 | text",
        "2 | version: 1;fail_on: high",
        "2 | version: 1;version: 1",
        "2 | version: 1;fail-on: none",
        "2 | version: 1;fail-on:",
        "2 | version: 1;fail-on: [high]",
        "2 | version: 1;detection: off",
        "2 | version: 1;scan: {}",
        "2 | version: 1;scan: {max-file-size-mb: 0}",
        "2 | version: 1;scan: {max-file-size-mb: 21}",
        "2 | version: 1;scan: {max-file-size-mb: 99999999999}",
        "3 | version: 1;scan:;  max-file-size-mb: many",
        "2 | version: 1;exclude: {files: '*.json'}",
        "2 | version: 1;exclude: {files: ['**']}",
        "3 | version: 1;exclude:;  directories: ['*']",
        "2 | version: 1;exclude: {files: ['../x']}",
        "2 | version: 1;exclude: {files: ['/etc']}",
        "2 | version: 1;exclude: {files: [1]}",
        "2 | version: 1;exclude: {folders: ['x']}",
        "2 | version: 1;rules: [{id: custom.a, description: x, type: API_KEY}]",
        "2 | version: 1;rules: [{id: github-token, description: x, type: API_KEY, pattern: '(?P<secret>x)'}]",
        "2 | version: 1;rules: [{id: custom.A, description: x, type: API_KEY, pattern: '(?P<secret>x)'}]",
        "2 | version: 1;rules: [{id: custom.a, description: x, type: KEY, pattern: '(?P<secret>x)'}]",
        "2 | version: 1;rules: [{id: custom.a, description: x, type: API_KEY, pattern: 'x'}]",
        "2 | version: 1;severity: {github-tokens: low}",
        "2 | version: 1;severity: {github-token: 'off'}",
        "2 | version: 1;severity: {github-token: false}",
        "3 | version: 1;suppressions:;- id: LL-3A9C21F04B7D",
        "4 | version: 1;suppressions:;- id: LL-3A9C21F04B7D;  reason: ' '",
        "3 | version: 1;suppressions:;- id: LL-3a9c21f04b7d;  reason: x",
        "3 | version: 1;suppressions:;- id: '*';  reason: x",
        "5 | version: 1;suppressions:;- id: LL-3A9C21F04B7D;  reason: x;  expires: 2027-02-29",
        "5 | version: 1;suppressions:;- id: LL-3A9C21F04B7D;  reason: x;  expires: 30.06.2027",
        "5 | version: 1;suppressions:;- id: LL-3A9C21F04B7D;  reason: x;  expires: never",
        "3 | version: 1;suppressions:;- {id: LL-3A9C21F04B7D, reason: x};- {id: LL-3A9C21F04B7D, reason: y}",
        "2 | version: 1;baseline: ../a.json",
        "2 | version: 1;baseline: /tmp/a.json",
        "2 | version: 1;baseline: 'a\\..\\..\\b.json'",
        "2 | version: 1;baseline: .git/a.json",
        "2 | version: 1;baseline: a.txt",
        "2 | version: 1;fail-on: &a high",
        "2 | version: 1;fail-on: *a",
        "2 | version: 1;fail-on: !!java.net.URL high",
        "2 | version: 1;exclude: !!set {files: []}",
        "3 | version: 1;exclude: [;fail-on: }",
        "2 | version: 1;---;version: 1"
    })
    void refusesEveryMistakeAndNamesItsLine(int line, String text) throws Exception {
        // In the list above, one entry ends with a repeated suppression in the line after.
        int expected = text.contains("reason: y") ? 4 : line;
        ConfigException refusal = assertThrows(ConfigException.class,
                () -> read(text.replace(";", "\n")));

        assertTrue(refusal.getMessage().contains("line " + expected + ":"), refusal.getMessage());
    }

    /** The file could contain a credential, and messages end up in the logs of a build. */
    @ParameterizedTest
    @ValueSource(strings = {"CANARY: 1", "version: CANARY", "version: 1\nCANARY: x",
        "version: 1\nfail-on: CANARY", "version: 1\nfail-on: {CANARY", "version: 1\nCANARY",
        "version: 1\nseverity: {CANARY: low}", "version: 1\nexclude: {files: ['../CANARY']}",
        "version: 1\nsuppressions: [{id: CANARY, reason: x}]",
        "version: 1\nsuppressions: [{id: LL-3A9C21F04B7D, reason: x, expires: CANARY}]",
        "version: 1\nrules: [{id: custom.CANARY, description: x, type: API_KEY, pattern: x}]",
        "version: 1\nrules: [{id: custom.a, description: x, type: API_KEY, pattern: '(CANARY'}]",
        "version: 1\nbaseline: ../CANARY", "version: 1\nfail-on: *CANARY", "!CANARY x"})
    void neverQuotesTheFile(String text) {
        ConfigException refusal = assertThrows(ConfigException.class, () -> read(text));

        assertFalse((refusal.getMessage() + refusal.suggestion()).contains("CANARY"));
        assertEquals(null, refusal.getCause(), "a cause could quote it too");
    }

    @Test
    void explainsTheOnlyVersion() {
        assertTrue(assertThrows(ConfigException.class, () -> read("version: 2")).getMessage()
                .contains("expected the number 1 here"));
    }

    @Test
    void refusesFilesThatAreMeantToDoHarm() throws Exception {
        assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            for (String text : java.util.List.of("", "# nothing", "[".repeat(400_000),
                    "a: ".repeat(100_000), "- ".repeat(200_000), "\"" + "x".repeat(400_000),
                    "version: 1\n" + "#".repeat(600_000),
                    "a: &a [x,x]\nb: &b [*a,*a]\nc: &c [*b,*b]\nversion: 1\n",
                    "version: 1\nexclude: {files: [" + "a,".repeat(501) + "a]}")) {
                assertThrows(ConfigException.class, () -> read(text));
            }
        });
    }

    @Test
    void refusesAFileThatWouldOtherwiseBeIgnored() throws Exception {
        Files.writeString(folder.resolve(".leaklens.yaml"), "version: 1");
        assertTrue(assertThrows(ConfigException.class, () -> ConfigReader.read(folder))
                .suggestion().contains("Rename"));
        Files.delete(folder.resolve(".leaklens.yaml"));

        Files.createDirectory(folder.resolve(".leaklens.yml"));
        assertThrows(ConfigException.class, () -> ConfigReader.read(folder));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "links need special rights there")
    void doesNotFollowLinks() throws Exception {
        Path project = Files.createDirectory(folder.resolve("project"));
        Files.writeString(folder.resolve("other.yml"), "version: 1");
        Files.createSymbolicLink(project.resolve(".leaklens.yml"), Path.of("../other.yml"));
        assertThrows(ConfigException.class, () -> ConfigReader.read(project));

        Files.createSymbolicLink(project.resolve("link"), folder);
        assertThrows(ConfigException.class, () -> Baseline.locate(project.toRealPath(), "link/a.json"));
        Files.writeString(folder.resolve("a.json"), "{\"version\": 1, \"findings\": []}");
        Files.createSymbolicLink(project.resolve("a.json"), folder.resolve("a.json"));
        assertThrows(ConfigException.class, () -> Baseline.read(project.resolve("a.json")));
    }

    private ProjectConfig read(String text) throws Exception {
        Files.writeString(folder.resolve(".leaklens.yml"), text);
        return ConfigReader.read(folder);
    }
}
