package com.leaklens.service;

import static com.leaklens.SyntheticRepository.git;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.exception.CaseException;
import com.leaklens.exception.LeakLensException;
import com.leaklens.exception.SecretInNoteException;
import com.leaklens.model.CaseEventKind;
import com.leaklens.model.CaseFile;
import com.leaklens.model.CaseState;
import com.leaklens.model.CheckResult;
import com.leaklens.model.ExposureCase;
import com.leaklens.reports.ReportFormat;
import com.leaklens.scanner.ScanOptions;

/** Follows cases in a real repository from detection until they are closed. */
class ExposureCaseServiceTest {

    private static final String SECRET = SyntheticSecrets.RANDOM_TEXT;

    @TempDir
    private Path folder;
    private Path project;
    private ApplicationServices services;
    private ExposureCaseService cases;

    @BeforeEach
    void createProject() throws Exception {
        project = folder.resolve("shop");
        SyntheticRepository repository = new SyntheticRepository(project);
        repository.commit("main", "readme.txt", "hello\n");
        repository.commit("main", "app.properties", "db.password=" + SECRET + "\n");
        repository.create();
        services = ApplicationServices.open(folder.resolve("data"));
        cases = services.cases();
    }

    @Test
    void followsACredentialUntilItsHistoryIsClean() throws Exception {
        investigate();
        assertEquals(CaseState.DETECTED, state());
        step(CaseEventKind.INVESTIGATING, "");
        step(CaseEventKind.ROTATION_REQUESTED, "Asked the owner");
        step(CaseEventKind.ROTATION_ATTESTED, "");
        assertEquals(CaseState.ROTATION_ATTESTED, state());

        investigate();
        assertEquals(CaseState.ROTATION_ATTESTED, state(), "the file still has it");
        assertThrows(CaseException.class, () -> step(CaseEventKind.CLOSED, "Done"));

        commitWithoutSecret();
        investigate();
        assertEquals(CaseState.HISTORY_CLEANUP_REQUIRED, state());
        assertThrows(CaseException.class, () -> step(CaseEventKind.CLOSED, " "),
                "history remains, so a reason is needed");

        // What a user would do with a tool for rewriting history. LEAKLENS never does this.
        git(project, "checkout", "-q", "--orphan", "clean");
        git(project, "commit", "-q", "-m", "clean");
        git(project, "branch", "-q", "-D", "main");
        investigate();
        assertEquals(CaseState.HISTORY_CLEANUP_VERIFIED, state());
        step(CaseEventKind.CLOSED, "");
        assertEquals("Closed", only().progress().describe());

        CaseFile file = cases.findCase(only().id()).orElseThrow();
        assertFalse(file.stillFound());
        assertEquals(2, file.timeline().orElseThrow().events().size(), "old evidence is kept");
    }

    @Test
    void reopensACaseWhenTheValueReturns() throws Exception {
        closeWithHistory();
        assertEquals("Closed, history remains", only().progress().describe());
        investigate();
        assertFalse(only().progress().isOpen(), "that history was known when it was closed");

        // The harmless name hides it from detection, so only its value gives it away.
        Files.writeString(project.resolve("app.properties"), "banner.label=" + SECRET + "\n");
        investigate();

        assertTrue(only().progress().isOpen());
        assertEquals(CaseEventKind.REOPENED, only().events().getLast().kind());
        assertFalse(only().events().getLast().byUser());
    }

    @Test
    void doesNotCallASmallerSearchProof() throws Exception {
        investigate();
        step(CaseEventKind.ROTATION_ATTESTED, "");
        ScanOptions fewer = new ScanOptions(Set.of("txt"), Set.of(".git"), 5_000_000);
        services.timelines(fewer).investigate(project.toString(), new SilentListener(),
                (finished, total) -> { });

        assertEquals(CheckResult.INCONCLUSIVE, only().progress().current().orElseThrow());
        assertEquals(CheckResult.INCONCLUSIVE, only().progress().history().orElseThrow());
        assertEquals(CaseState.ROTATION_ATTESTED, state());
        assertTrue(only().events().getLast().detail().contains("fewer files"));
    }

    @Test
    void ignoresAnInvestigationThatStartedBeforeTheStatement() throws Exception {
        investigate();
        commitWithoutSecret();
        services.timelines(ScanOptions.defaults()).investigate(project.toString(),
                new SilentListener(), (finished, total) -> {
                    if (finished == 1) {
                        try {
                            step(CaseEventKind.ROTATION_ATTESTED, "");
                        } catch (LeakLensException e) {
                            throw new IllegalStateException(e);
                        }
                    }
                });

        assertEquals(CaseState.ROTATION_ATTESTED, state());
        investigate();
        assertEquals(CaseState.HISTORY_CLEANUP_REQUIRED, state());
    }

    @Test
    void recordsOnlyNews() throws Exception {
        investigate();
        investigate();
        investigate();
        assertEquals(List.of(CaseEventKind.OPENED, CaseEventKind.CHECKED),
                only().events().stream().map(event -> event.kind()).toList());
    }

    @Test
    void refusesCredentialsAndLongTextInNotes() throws Exception {
        investigate();
        assertThrows(SecretInNoteException.class,
                () -> step(CaseEventKind.NOTE, "It was " + SECRET));
        assertThrows(CaseException.class, () -> step(CaseEventKind.NOTE, "x ".repeat(1_500)));
        assertThrows(CaseException.class, () -> step(CaseEventKind.NOTE, " "));
        assertThrows(CaseException.class, () -> step(CaseEventKind.DISMISSED, ""));
        assertThrows(CaseException.class, () -> step(CaseEventKind.CHECKED, "Trust me"));
        assertThrows(CaseException.class, () -> cases.takeStep(99, CaseEventKind.NOTE, "x"));
        assertEquals(2, only().events().size());
    }

    @Test
    void exportsWithoutValuesAndPersonalDetails() throws Exception {
        closeWithHistory();
        step(CaseEventKind.NOTE, "=private remark");
        for (ReportFormat format : ReportFormat.values()) {
            String shared = export(format, false);
            String complete = export(format, true);

            for (String text : List.of("CASE-0001", "app.properties", "Introduced",
                    "Closed, history remains", "not verify it", "Blast radius")) {
                assertTrue(shared.contains(text), format + " " + text);
            }
            assertFalse(shared.contains("private remark"));
            assertFalse(shared.contains("Test Author"));
            assertTrue(complete.contains("private remark"));
            assertTrue(complete.contains("author@example.invalid"));
            assertFalse(complete.contains(SECRET));
            assertFalse(complete.contains(only().fingerprint()), "the short ID is enough");
        }
        assertTrue(export(ReportFormat.CSV, true).contains("\"'=private remark\""));
    }

    private String export(ReportFormat format, boolean everything) throws Exception {
        Path file = folder.resolve("case." + format.extension());
        services.reports().exportCase(only().id(), format, everything, everything, file);
        if (format == ReportFormat.CSV) {
            return Files.readString(file, StandardCharsets.UTF_8);
        }
        try (var document = Loader.loadPDF(file.toFile())) {
            // Long text continues on the next line of the page.
            return new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
        }
    }

    private void closeWithHistory() throws Exception {
        investigate();
        commitWithoutSecret();
        step(CaseEventKind.ROTATION_ATTESTED, "");
        investigate();
        step(CaseEventKind.CLOSED, "The old value no longer works");
    }

    private void commitWithoutSecret() throws Exception {
        Files.writeString(project.resolve("app.properties"), "db.host=localhost\n");
        git(project, "add", "app.properties");
        git(project, "commit", "-q", "-m", "clean");
    }

    private void investigate() throws LeakLensException {
        services.timelines(ScanOptions.defaults()).investigate(project.toString(),
                new SilentListener(), (finished, total) -> { });
    }

    private void step(CaseEventKind kind, String text) throws LeakLensException {
        cases.takeStep(only().id(), kind, text);
    }

    private CaseState state() throws LeakLensException {
        return only().progress().state();
    }

    private ExposureCase only() throws LeakLensException {
        List<ExposureCase> found =
                cases.findCases(services.history().findProjects().getFirst().id());
        assertEquals(1, found.size());
        return found.getFirst();
    }
}
