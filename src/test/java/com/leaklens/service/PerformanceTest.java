package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.model.CredentialType;
import com.leaklens.model.DiscoveryResult;
import com.leaklens.model.ExposureTimeline;
import com.leaklens.model.Finding;
import com.leaklens.model.Project;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.RiskFactor;
import com.leaklens.model.SavedInvestigation;
import com.leaklens.model.ScanResult;
import com.leaklens.model.ScanSummary;
import com.leaklens.reports.ReportFormat;
import com.leaklens.scanner.ScanOptions;

/**
 * Guards against changes that make LEAKLENS much slower. The limits are many times longer than
 * a normal run, so that a busy or old computer does not make these tests fail.
 */
class PerformanceTest {

    private static final int FILES = 1_000;
    private static final int SCANS = 10;
    private static final int FINDINGS = 1_000;
    private static final int COMMITS = 5_000;

    @TempDir
    private Path folder;

    /** About 12 MB of ordinary code, with one password in every hundredth file. */
    @Test
    void scansALargeProject() throws Exception {
        String method = """
                    /** Calculates the total for one order and writes it to the log. */
                    public long total(Order order) {
                        String label = "Order total: ";
                        long sum = order.items().stream().mapToLong(Item::price).sum();
                        logger.info(label + sum);
                        return sum;
                    }
                """;
        Path project = folder.resolve("large");
        for (int i = 0; i < FILES; i++) {
            Path file = project.resolve("src/package" + i / 50 + "/Service" + i + ".java");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "class Service" + i + " {\n" + method.repeat(36)
                    + (i % 100 == 0 ? "    String password = \"sunflower-" + i + "\";\n" : "") + "}\n");
        }
        ApplicationServices services = ApplicationServices.open(folder.resolve("data"));

        ScanResult result = assertTimeout(Duration.ofSeconds(40),
                () -> services.scans().scan(project, new SilentListener()));

        assertEquals(FILES, result.discovery().files().size());
        assertEquals(FILES / 100, result.findings().size());
    }

    @Test
    void handlesALongHistory() throws Exception {
        ApplicationServices services = ApplicationServices.open(folder.resolve("data"));
        assertTimeout(Duration.ofSeconds(40), () -> {
            ScanSummary last = null;
            for (int i = 0; i < SCANS; i++) {
                last = services.history().save(largeScan(i));
            }
            HistoryService history = services.history();
            assertEquals(FINDINGS + SCANS - 1, history.findTrackedFindings().size());
            assertEquals(FINDINGS + 1, history.compare(
                    history.findPreviousScan(last).orElseThrow(), last).findings().size());
            services.reports().export(last, ReportFormat.PDF, false, folder.resolve("report.pdf"));
        });
    }

    /** 5,000 commits on a file with a password, which is also added to and removed from others. */
    @Test
    void investigatesALongGitHistory() throws Exception {
        Path project = folder.resolve("repository");
        SyntheticRepository repository = new SyntheticRepository(project);
        String password = "password=" + SyntheticSecrets.RANDOM_TEXT + "\n";
        for (int i = 0; i < COMMITS; i++) {
            String other = "module" + i % 100 + "/app.properties";
            repository.commit("main", "main.properties", "# version " + i + "\n" + password,
                    other, i / 100 % 2 == 0 ? password + "# " + i : "# " + i);
        }
        repository.create();
        ApplicationServices services = ApplicationServices.open(folder.resolve("data"));

        SavedInvestigation saved = assertTimeout(Duration.ofSeconds(60),
                () -> services.timelines(ScanOptions.defaults()).investigate(project.toString(),
                        new SilentListener(), (finished, total) -> { }));

        assertEquals(COMMITS, saved.investigation().commits());
        ExposureTimeline timeline = saved.investigation().timelines().getFirst();
        assertEquals(COMMITS, timeline.commits());
        // One event for the main file and one for the other file in every commit.
        assertEquals(2 * COMMITS, timeline.events().size());
    }

    /** Each scan finds one new secret and no longer finds the oldest one. */
    private ScanResult largeScan(int number) {
        List<Finding> findings = new ArrayList<>();
        for (int i = number; i < number + FINDINGS; i++) {
            findings.add(new Finding(CredentialType.PASSWORD, "src/file" + i + ".yml", 1, 80, Finding.MASK,
                    new RiskAssessment(List.of(new RiskFactor("Test", 50, 100, "test"))),
                    String.format("%064x", i)));
        }
        Instant time = Instant.parse("2026-01-10T10:00:00Z").plusSeconds(number);
        return new ScanResult(Project.fromDirectory(folder), time, time,
                new DiscoveryResult(folder, List.of(), List.of()), findings, 0);
    }
}
