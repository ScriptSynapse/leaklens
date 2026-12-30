package com.leaklens.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.exception.ConfigException;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.FindingPlace;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.Severity;
import com.leaklens.model.SkipReason;
import com.leaklens.output.BaselineOutput;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.SilentListener;

/** Checks what a configuration does to the result of a scan. */
class ProjectConfigTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 30);

    @TempDir
    private Path project;

    @BeforeEach
    void createProject() throws Exception {
        project = project.toRealPath();
        write("a.yml", "password: " + SyntheticSecrets.PASSWORD + "\n");
        write("b.yml", "token: " + SyntheticSecrets.GITHUB_TOKEN + "\n");
    }

    @Test
    void aSuppressionEndsAfterItsLastDay() throws Exception {
        String id = id("a.yml");
        write(".leaklens.yml", "version: 1\nsuppressions:\n- id: " + id
                + "\n  reason: Test\n  expires: 2027-06-30\n");

        CheckReport lastDay = check(TODAY);
        assertEquals(List.of("b.yml"), paths(lastDay));
        assertEquals("a.yml", lastDay.config().suppressed().getFirst().getRelativePath());
        assertEquals(List.of(), lastDay.config().notices());

        CheckReport nextDay = check(TODAY.plusDays(1));
        assertEquals(List.of("a.yml", "b.yml"), paths(nextDay).stream().sorted().toList());
        assertEquals(List.of(), nextDay.config().suppressed());
        assertEquals(List.of("The suppression of " + id + " (line 3) expired on 2027-06-30."),
                nextDay.config().notices());
    }

    @Test
    void reportsASuppressionThatIsNotNeeded() throws Exception {
        write(".leaklens.yml",
                "version: 1\nsuppressions: [{id: LL-000000000000, reason: Test}]\n");
        assertTrue(check(TODAY).config().notices().getFirst().contains("not needed any more"));

        // The finding could be in the file that was not examined.
        write("large.yml", "x".repeat(5_300_000));
        assertEquals(List.of(), check(TODAY).config().notices());
    }

    @Test
    void theBaselineOnlyCoversOldFindings() throws Exception {
        write(".leaklens.yml", "version: 1\nbaseline: base.json\n");
        assertThrows(ConfigException.class, () -> check(TODAY), "it does not exist yet");

        write("base.json", BaselineOutput.write(
                check(ProjectConfig.NONE, TODAY).findings()));
        CheckReport old = check(TODAY);
        assertTrue(old.isClean());
        assertEquals(2, old.config().inBaseline());
        assertFalse(Files.readString(project.resolve("base.json"))
                .contains(SyntheticSecrets.PASSWORD));

        write("c.yml", "password: " + SyntheticSecrets.PASSWORD + "\n");
        assertEquals(List.of("c.yml"), paths(check(TODAY)));

        Files.delete(project.resolve("a.yml"));
        assertEquals(List.of("1 finding in the baseline no longer exists."),
                check(TODAY).config().notices());
    }

    @Test
    void neverCallsAnOldFindingResolvedWithoutALook() throws Exception {
        write("docs/c.yml", "password: " + SyntheticSecrets.PASSWORD + "\n");
        write("d.yml", "password: " + SyntheticSecrets.PASSWORD + "\n");
        String baseline = BaselineOutput.write(check(ProjectConfig.NONE, TODAY).findings());
        write("base.json", baseline.replaceFirst("(\"rule\": \")named-value(\",\\s+\"path\": \"d)",
                "$1custom.gone$2"));
        write(".leaklens.yml", "version: 1\nbaseline: base.json\n"
                + "exclude: {directories: [docs]}\n");
        write("a.yml", "x".repeat(5_300_000));
        write("d.yml", "");
        Files.delete(project.resolve("b.yml"));

        BaselineMatch match = check(TODAY).config().baseline();

        assertEquals(List.of("b.yml"), match.resolved().stream().map(Baseline.Entry::path).toList());
        assertEquals(List.of("a.yml", "d.yml", "docs/c.yml"),
                match.notChecked().stream().map(Baseline.Entry::path).sorted().toList());
    }

    @Test
    void aHostilePathInTheBaselineDoesNotSlowACheckDown() {
        PathSet paths = new PathSet();
        paths.add("a/b");
        paths.add("c.yml");
        assertTrue(paths.covers("a/b") && paths.covers("a/b/c") && paths.covers("c.yml"));
        assertFalse(paths.covers("a") || paths.covers("a/bc") || paths.covers("") || paths.covers("/"));
        String deep = "a/".repeat(20_000);
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            for (int i = 0; i < 500; i++) {
                assertFalse(paths.covers(deep));
            }
        });
    }

    /** The next two can only be told apart by the values, which the baseline does not contain. */
    @Test
    void aChangedCredentialIsNewWhenItIsStaged() throws Exception {
        write("base.json", BaselineOutput.write(check(ProjectConfig.NONE, TODAY).findings()));
        write(".leaklens.yml", "version: 1\nbaseline: base.json\n");
        SyntheticRepository.git(project, "init", "-q");
        SyntheticRepository.git(project, "add", ".");
        SyntheticRepository.git(project, "commit", "-q", "-m", "x");
        write("a.yml", "password: " + "another-" + "Secret-7319\n");
        SyntheticRepository.git(project, "add", ".");

        assertTrue(check(TODAY).isClean(), "the place is still the same");
        assertEquals(List.of("a.yml"),
                paths(create(ConfigReader.read(project), TODAY).runStaged(project, Map.of())));
    }

    @Test
    void anExpiredSuppressionIsNotHiddenByTheBaseline() throws Exception {
        write("base.json", BaselineOutput.write(check(ProjectConfig.NONE, TODAY).findings()));
        write(".leaklens.yml", "version: 1\nbaseline: base.json\nsuppressions:\n- id: "
                + id("a.yml") + "\n  reason: Test\n  expires: 2020-01-01\n");

        assertEquals(List.of("a.yml"), paths(check(TODAY)));
    }

    @Test
    void aChangedSeverityIsUsedAndTheScoreStays() throws Exception {
        write(".leaklens.yml",
                "version: 1\nseverity: {github-token: informational, named-value: critical}\n");
        CheckReport report = check(TODAY);

        assertEquals(List.of("a.yml", "b.yml"), paths(report), "most severe first");
        assertEquals(Severity.CRITICAL, report.severityOf(report.findings().getFirst()));
        assertEquals(check(ProjectConfig.NONE, TODAY).findings().stream()
                .map(Finding::getRiskScore).sorted().toList(),
                report.findings().stream().map(Finding::getRiskScore).sorted().toList());
        assertEquals(1, report.findingsFrom(Severity.LOW).size());
    }

    @Test
    void excludesFilesAndFoldersAndCountsThem() throws Exception {
        write("docs/a.yml", "password: x7Kp2mQ9\n");
        write("other/docs", "");
        write(".leaklens.yml",
                "version: 1\nexclude: {files: [a.yml, docs], directories: [docs, b.yml]}\n");

        CheckReport report = check(TODAY);

        assertEquals(List.of("b.yml"), paths(report));
        assertEquals(3, report.coverage().leftOut().get(SkipReason.EXCLUDED_PATH));
    }

    @Test
    void usesRulesOfTheProjectEverywhere() throws Exception {
        String token = "acme_" + "k3j5h2g8f6d4s1a9";
        write("notes " + token + ".md", "Our key is " + token + " for now.\n");
        write(".leaklens.yml", "version: 1\nrules: [{id: custom.acme, description: Acme token, "
                + "type: api-key, pattern: '(?P<secret>acme_[a-z0-9]{16})'}]\n");

        Finding finding = check(TODAY).findings().stream()
                .filter(item -> item.getPlace().ruleId().equals("custom.acme")).findFirst()
                .orElseThrow();

        assertEquals(12, finding.getPlace().column());
        assertFalse(finding.getRelativePath().contains(token));
        assertEquals("Acme token", check(TODAY).rules().get("custom.acme"));
    }

    @Test
    void saysWhichRuleIsNotUsable() throws Exception {
        write("c.txt", "a".repeat(20_000));
        write(".leaklens.yml", "version: 1\nrules: [{id: custom.a, description: x, type: password, "
                + "pattern: '(?P<secret>a)'}]\n");
        assertTrue(assertThrows(ConfigException.class, () -> check(TODAY)).getMessage()
                .contains("custom.a "));

        SyntheticRepository.git(project, "init", "-q");
        SyntheticRepository.git(project, "add", ".");
        assertThrows(ConfigException.class,
                () -> create(ConfigReader.read(project), TODAY).runStaged(project, Map.of()));
    }

    /** Names can contain anything in Linux and in Git, and the file has to be readable again. */
    @Test
    void readsEveryBaselineThatItWrites() throws Exception {
        // The last two are invisible, and one of them has two units.
        String name = "ü 日本 \uD83D\uDE00 '&*!#%,[]{}: \"\\\n\t\u0007 \u202e\uDB40\uDC41.yml";
        FindingPlace place = FindingPlace.of("named-value", name, "x", 1, 1);
        write("base.json", BaselineOutput.write(List.of(new Finding(CredentialType.PASSWORD, name,
                1, 80, Finding.MASK, new RiskAssessment(List.of()), "f", place))));

        assertEquals(Set.of(place.id()),
                Baseline.read(project.resolve("base.json")).orElseThrow().findingIds());
    }

    private String id(String path) throws Exception {
        return check(ProjectConfig.NONE, TODAY).findings().stream()
                .filter(finding -> finding.getRelativePath().equals(path)).findFirst()
                .orElseThrow().getPlace().id();
    }

    private CheckReport check(LocalDate today) throws Exception {
        return check(ConfigReader.read(project), today);
    }

    private CheckReport check(ProjectConfig config, LocalDate today) throws Exception {
        return create(config, today).run(project, new SilentListener());
    }

    private static ProjectCheck create(ProjectConfig config, LocalDate today) {
        return new ProjectCheck(ScanOptions.forDevelopers(), PathExclusions.NONE, config, today);
    }

    private static List<String> paths(CheckReport report) {
        return report.findings().stream().map(Finding::getRelativePath).toList();
    }

    private void write(String relativePath, String content) throws IOException {
        Path file = project.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
