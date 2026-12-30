package com.leaklens.output;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.leaklens.SyntheticSecrets;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingPlace;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.Severity;
import com.leaklens.project.BaselineMatch;
import com.leaklens.project.CheckReport;
import com.leaklens.project.ConfigEffect;
import com.leaklens.project.ProjectCheck;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.SilentListener;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the reports with another program's code, because LEAKLENS writes JSON itself. */
class OutputFormatTest {

    @TempDir
    private Path project;

    @BeforeEach
    void createProject() throws Exception {
        Files.createDirectories(project.resolve("my docs/ü"));
        Files.writeString(project.resolve("my docs/ü/a #1%.yml"),
                "x: 1\n  password: " + SyntheticSecrets.PASSWORD + "\n");
        Files.writeString(project.resolve("b.py"), "token = '" + SyntheticSecrets.GITHUB_TOKEN
                + "'\nother = '" + SyntheticSecrets.GITHUB_TOKEN + "'\n");
        Files.writeString(project.resolve("large.yml"), "x".repeat(2_000_000));
        Files.writeString(project.resolve("logo.png"), "");
    }

    @Test
    void writesJsonThatFollowsItsPublishedSchema() throws Exception {
        String json = OutputFormat.JSON.write(check(1), Severity.CRITICAL);

        assertValid(json, Files.readString(Path.of("docs/schema/leaklens-report-1.schema.json")));
        JsonNode root = JsonMapper.shared().readTree(json);
        assertFalse(root.at("/complete").asBoolean());
        assertEquals("all", root.at("/scope").asString());
        assertEquals("critical", root.at("/failOn").asString());
        assertEquals("large.yml", root.at("/coverage/notExamined/0/path").asString());
        assertEquals("too-large", root.at("/coverage/notExamined/0/reason").asString());
        assertEquals(1, root.at("/coverage/leftOut/unsupported-type").asInt());
        assertEquals(3, root.at("/findings").size());
        JsonNode token = root.at("/findings/0");
        assertEquals("github-token", token.at("/ruleId").asString());
        assertEquals(token.at("/credential"), root.at("/findings/1/credential"),
                "the same credential in two places");
        assertEquals(token.at("/score").asInt(), token.at("/risk").valueStream()
                .mapToInt(factor -> factor.at("/points").asInt()).sum());
    }

    @Test
    void writesSarifThatFollowsTheOfficialSchema() throws Exception {
        String sarif = OutputFormat.SARIF.write(check(1), Severity.MEDIUM);

        assertValid(sarif, sarifSchema());
        JsonNode run = JsonMapper.shared().readTree(sarif).at("/runs/0");
        assertFalse(run.at("/invocations/0/executionSuccessful").asBoolean());
        assertEquals("large.yml", run.at("/invocations/0/toolExecutionNotifications/0/locations/0"
                + "/physicalLocation/artifactLocation/uri").asString());
        run.at("/results").valueStream().forEach(result -> assertEquals(
                result.at("/ruleId").asString(), run.at("/tool/driver/rules/"
                        + result.at("/ruleIndex").asInt() + "/id").asString()));
        JsonNode password = run.at("/results").valueStream()
                .filter(result -> result.at("/ruleId").asString().equals("named-value"))
                .findFirst().orElseThrow().at("/locations/0/physicalLocation");
        assertEquals("my docs/ü/a #1%.yml",
                URI.create(password.at("/artifactLocation/uri").asString()).getPath());
        assertEquals(2, password.at("/region/startLine").asInt());
        assertEquals(13, password.at("/region/startColumn").asInt());
        assertTrue(password.at("/region/endColumn").isMissingNode(),
                "the end would show the length of the credential");
    }

    /** Makes sure that the schema really is applied. */
    @Test
    void theSchemaRefusesOtherContent() throws Exception {
        assertFalse(validate("{\"version\": \"2.1.0\"}", sarifSchema()).isEmpty());
    }

    @Test
    void reportsACompleteCheckWithoutFindings() throws Exception {
        try (var files = Files.list(project)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Files.delete(file);
            }
        }
        Files.delete(project.resolve("my docs/ü/a #1%.yml"));
        Files.writeString(project.resolve("a.yml"), "a: b");
        CheckReport report = check(5);

        String sarif = OutputFormat.SARIF.write(report, Severity.MEDIUM);
        assertValid(sarif, sarifSchema());
        assertTrue(JsonMapper.shared().readTree(sarif)
                .at("/runs/0/invocations/0/executionSuccessful").asBoolean());
        assertTrue(OutputFormat.TEXT.write(report, Severity.MEDIUM)
                .startsWith("No potential credentials found."));
    }

    @Test
    void everyFormatShowsWhatTheConfigurationChanged() throws Exception {
        CheckReport all = check(5);
        Finding suppressed = all.findings().getLast();
        ConfigEffect effect = new ConfigEffect(true,
                Map.of("github-token", Severity.INFORMATIONAL), List.of(suppressed),
                new BaselineMatch(Collections.nCopies(7, suppressed), List.of(), List.of()),
                List.of("Notice"));
        CheckReport report = new CheckReport(all.findings().subList(0, 1), all.coverage(),
                all.rules(), effect);

        String json = OutputFormat.JSON.write(report, Severity.LOW);
        assertValid(json, Files.readString(Path.of("docs/schema/leaklens-report-1.schema.json")));
        JsonNode root = JsonMapper.shared().readTree(json);
        assertEquals(7, root.at("/configuration/inBaseline").asInt());
        assertEquals(suppressed.getPlace().id(),
                root.at("/configuration/suppressed/0/id").asString());
        assertEquals("informational", root.at("/findings/0/severity").asString());
        assertEquals("high", root.at("/findings/0/scoreSeverity").asString());

        String sarif = OutputFormat.SARIF.write(report, Severity.LOW);
        assertValid(sarif, sarifSchema());
        assertEquals("note", JsonMapper.shared().readTree(sarif).at("/runs/0/results/0/level")
                .asString());
        assertTrue(sarif.contains("Notice"));

        String text = OutputFormat.TEXT.write(report, Severity.LOW);
        assertTrue(text.contains("INFORMATIONAL"));
        assertTrue(text.contains("otherwise high"), text);
        assertTrue(text.contains("Not counted: 1 suppressed, 7 in the baseline."));
        assertTrue(text.contains("  Notice"));
    }

    @Test
    void theTextExplainsEachFindingAndEveryGap() throws Exception {
        String text = OutputFormat.TEXT.write(check(1), Severity.MEDIUM);

        assertTrue(text.contains("b.py:1:10"), text);
        assertTrue(text.contains("Rule: github-token (GitHub token)"));
        assertTrue(text.contains("matches a known credential format"));
        assertTrue(text.contains("3 potential credentials found, 3 of severity medium or higher."));
        assertTrue(text.contains("INCOMPLETE"));
        assertTrue(text.contains("large.yml (larger than the size limit)"));
    }

    @ParameterizedTest
    @EnumSource
    void givesTheSameTextEveryTime(OutputFormat format) throws Exception {
        assertEquals(format.write(check(1), Severity.LOW), format.write(check(1), Severity.LOW));
    }

    /** Anyone who can add a file can choose its name. */
    @ParameterizedTest
    @EnumSource
    void neverPassesOnControlCharacters(OutputFormat format) throws Exception {
        String path = "a\u001b[2J\u0007\u202e\u009b\"\\.yml";
        CheckReport report = new CheckReport(List.of(new Finding(CredentialType.PASSWORD, path, 1,
                80, Finding.MASK, new RiskAssessment(List.of()), "f",
                FindingPlace.of("named-value", path, "x", 1, 1))),
                check(5).coverage(), check(5).rules());

        String text = format.write(report, Severity.LOW);

        assertTrue(text.chars().allMatch(c -> c == '\n' || c == '\r' || c >= ' ' && c != '\u202e'
                && (c < 0x7f || c > 0x9f)));
        if (format == OutputFormat.JSON) {
            assertEquals(path, JsonMapper.shared().readTree(text).at("/findings/0/path").asString());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"a:b.yml", "a b.yml", "100%.yml", "a#b?.yml", "日本.yml", "a/b.yml", "[x].yml"})
    void writesAddressesThatLeadBackToTheFile(String path) {
        URI uri = URI.create(SarifOutput.toUri(path));

        assertEquals(path, uri.getPath());
        assertFalse(uri.isAbsolute());
    }

    private CheckReport check(int megabytes) throws Exception {
        ScanOptions options = ScanOptions.forDevelopers();
        return new ProjectCheck(new ScanOptions(options.extensions(), options.excludedDirectories(),
                megabytes * 1024L * 1024), PathExclusions.NONE).run(project, new SilentListener());
    }

    private static String sarifSchema() throws Exception {
        try (var input = OutputFormatTest.class
                .getResourceAsStream("/schemas/sarif-schema-2.1.0.json")) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void assertValid(String json, String schema) {
        assertEquals(List.of(), validate(json, schema));
    }

    private static List<String> validate(String json, String schema) {
        return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(schema, InputFormat.JSON).validate(json, InputFormat.JSON)
                .stream().map(Object::toString).toList();
    }
}
