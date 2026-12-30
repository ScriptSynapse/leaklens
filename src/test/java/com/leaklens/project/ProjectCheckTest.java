package com.leaklens.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticSecrets;
import com.leaklens.model.Finding;
import com.leaklens.model.Severity;
import com.leaklens.model.SkipReason;
import com.leaklens.scanner.PathExclusions;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.service.SilentListener;

class ProjectCheckTest {

    @TempDir
    private Path project;

    @Test
    void namesTheRuleAndTheExactPlace() throws Exception {
        write("src/App.java", "// first line\n  String password = \"sunflower\";");

        Finding finding = check().findings().getFirst();

        assertEquals("named-value", finding.getPlace().ruleId());
        assertEquals(2, finding.getLineNumber());
        assertEquals(22, finding.getPlace().column(), "the first character of the value");
        assertTrue(finding.getPlace().id().matches("LL-[0-9A-F]{12}"));
    }

    /** The identifier will be in files that everyone can read, so it must not depend on this. */
    @Test
    void identifiesAPlaceWithoutUsingTheCredential() throws Exception {
        write("a.yml", "password: sunflower");
        Finding before = check().findings().getFirst();
        write("a.yml", "# moved down\n\npassword: " + SyntheticSecrets.PASSWORD);
        Finding after = check().findings().getFirst();

        assertEquals(before.getPlace().id(), after.getPlace().id());
        assertNotEquals(before.getFingerprint(), after.getFingerprint());
    }

    @Test
    void givesEveryFindingAnIdentifierOfItsOwn() throws Exception {
        write("a.yml", "db:\n  password: sunflower\nmail:\n  password: sunflower\n");
        write("b.yml", "db:\n  password: sunflower\n");
        write("c.py", "password = 'sunflower'\npassword = 'marigold'\n");

        List<String> ids = check().findings().stream().map(item -> item.getPlace().id()).toList();

        assertEquals(5, ids.size());
        assertEquals(5, ids.stream().distinct().count());
    }

    /** Otherwise the second key would inherit the identifier, and a suppression, of the first. */
    @Test
    void tellsKnownFormatsApartByTheirNames() throws Exception {
        write("a.py", "first = '" + SyntheticSecrets.GITHUB_TOKEN + "'\n"
                + "second = '" + SyntheticSecrets.GITHUB_TOKEN + "'\n");
        String second = check().findings().get(1).getPlace().id();
        write("a.py", "second = '" + SyntheticSecrets.GITHUB_TOKEN + "'\n");

        assertEquals(second, check().findings().getFirst().getPlace().id());
    }

    @Test
    void findsKeysThatOnlyTheLongerListIncludes() throws Exception {
        for (String name : List.of("id.pem", "id_ed25519", "main.go", "deploy.sh", "main.tf",
                "App.tsx", "Dockerfile")) {
            write(name, SyntheticSecrets.privateKey(name));
        }

        assertEquals(7, check().findings().size());
    }

    @Test
    void isCleanOnlyIfEverythingWasExamined() throws Exception {
        write("a.yml", "a: b");
        write("logo.png", "not scanned on purpose");
        write("node_modules/x.js", "not scanned on purpose");
        assertTrue(check().isClean());

        write("large.yml", "x".repeat(200));
        ScanOptions small = new ScanOptions(ScanOptions.forDevelopers().extensions(),
                ScanOptions.forDevelopers().excludedDirectories(), 100);
        CheckReport report = new ProjectCheck(small, PathExclusions.NONE).run(project, new SilentListener());

        assertTrue(report.findings().isEmpty());
        assertFalse(report.isClean());
        assertEquals("large.yml", report.coverage().notExamined().getFirst().relativePath());
        assertEquals(1, report.coverage().leftOut().get(SkipReason.UNSUPPORTED_TYPE));
        assertEquals(1, report.coverage().leftOut().get(SkipReason.EXCLUDED_DIRECTORY));
    }

    @Test
    void isNotCleanIfThereWasNothingToExamine() throws Exception {
        write("program.unknown", "password = 'sunflower'");

        CheckReport report = check();

        assertTrue(report.findings().isEmpty());
        assertFalse(report.isClean());
    }

    @Test
    void selectsFindingsByTheirSeverity() throws Exception {
        write("prod/.env", "DB_PASSWORD=" + SyntheticSecrets.RANDOM_TEXT);
        write("src/test/a.py", "password = 'test1234'");
        CheckReport report = check();

        assertEquals(2, report.findings().size());
        assertEquals(1, report.findingsFrom(Severity.HIGH).size());
        assertEquals(2, report.findingsFrom(Severity.INFORMATIONAL).size());
    }

    @Test
    void leavesNothingBehind() throws Exception {
        write("a.yml", "password: sunflower");

        check();

        try (var files = Files.walk(project)) {
            assertEquals(2, files.count(), "the folder and its only file");
        }
    }

    private CheckReport check() throws Exception {
        return new ProjectCheck(ScanOptions.forDevelopers(), PathExclusions.NONE).run(project, new SilentListener());
    }

    private void write(String relativePath, String content) throws IOException {
        Path file = project.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
