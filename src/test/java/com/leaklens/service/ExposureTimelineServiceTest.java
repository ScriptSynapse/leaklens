package com.leaklens.service;

import static com.leaklens.SyntheticRepository.DELETED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.exception.GitHistoryException;
import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.model.SavedInvestigation;
import com.leaklens.model.SavedProject;
import com.leaklens.scanner.ScanOptions;

class ExposureTimelineServiceTest {

    @TempDir
    private Path folder;
    private Path project;
    private ApplicationServices services;
    private ExposureTimelineService timelines;

    @BeforeEach
    void createProject() throws Exception {
        project = folder.resolve("shop");
        SyntheticRepository repository = new SyntheticRepository(project);
        repository.commit("main", "app.properties", "password=" + SyntheticSecrets.RANDOM_TEXT + "\n",
                "keys.py", "key = '" + SyntheticSecrets.GITHUB_TOKEN + "'\n");
        repository.commit("main", "app.properties", DELETED);
        repository.tag("v1", "main");
        repository.create();
        services = ApplicationServices.open(folder.resolve("data"));
        timelines = services.timelines(ScanOptions.defaults());
    }

    @Test
    void savesAndLoadsAllEvidence() throws Exception {
        int[] progress = {0, 0};
        SavedInvestigation saved = timelines.investigate(project.toString(), new SilentListener(),
                (finished, total) -> {
                    progress[0] = finished;
                    progress[1] = total;
                });

        SavedProject stored = services.history().findProjects().getFirst();
        SavedInvestigation loaded = services.cases().findLatestInvestigation(stored.id()).orElseThrow();
        // Times are saved in milliseconds, so only these two can differ in the last digits.
        assertEquals(saved.id(), loaded.id());
        assertEquals(saved.investigation().timelines(), loaded.investigation().timelines());
        assertEquals(saved.investigation().scope(), loaded.investigation().scope());
        assertEquals(saved.investigation().gaps(), loaded.investigation().gaps());
        assertEquals(saved.investigation().project(), loaded.investigation().project());
        assertEquals("main", loaded.investigation().headBranch());
        assertEquals(2, loaded.investigation().commits());
        assertEquals(2, loaded.investigation().timelines().size());
        assertEquals(List.of(4, 4), List.of(progress[0], progress[1]));
    }

    @Test
    void neverStoresACredential() throws Exception {
        timelines.investigate(project.toString(), new SilentListener(), (finished, total) -> { });

        StringBuilder stored = new StringBuilder();
        try (var files = Files.walk(folder.resolve("data"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                stored.append(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1));
            }
        }
        assertTrue(stored.indexOf("app.properties") >= 0, "proves that the search works");
        assertFalse(stored.indexOf(SyntheticSecrets.RANDOM_TEXT) >= 0);
    }

    @Test
    void deletesTheEvidenceWithItsProject() throws Exception {
        timelines.investigate(project.toString(), new SilentListener(), (finished, total) -> { });
        long id = services.history().findProjects().getFirst().id();

        services.history().deleteProject(id);

        assertTrue(services.cases().findLatestInvestigation(id).isEmpty());
    }

    @Test
    void explainsFoldersItCannotInvestigate() {
        assertThrows(InvalidDirectoryException.class, () -> timelines.investigate("",
                new SilentListener(), (finished, total) -> { }));
        GitHistoryException error = assertThrows(GitHistoryException.class,
                () -> timelines.investigate(folder.toString(), new SilentListener(),
                        (finished, total) -> { }));
        assertTrue(error.suggestion().contains(".git"));
    }
}
