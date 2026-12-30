package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.exception.HistoryUnusableException;
import com.leaklens.model.CheckResult;
import com.leaklens.model.ExposureCase;
import com.leaklens.scanner.ScanOptions;

/**
 * A history without its key recognises nothing. LEAKLENS must then say so, and never record that
 * a credential is gone.
 */
class LostHistoryTest {

    @TempDir
    private Path folder;
    private DataFolder data;
    private Path project;

    @BeforeEach
    void investigateAProject() throws Exception {
        data = new DataFolder(folder.resolve("data"));
        project = folder.resolve("shop");
        SyntheticRepository repository = new SyntheticRepository(project);
        repository.commit("main", "app.properties",
                "db.password=" + SyntheticSecrets.RANDOM_TEXT + "\n");
        repository.create();
        investigate(open());
    }

    @Test
    void refusesToWorkWithoutTheKeyUntilItIsBack() throws Exception {
        byte[] key = Files.readAllBytes(data.fingerprintKey());
        Files.delete(data.fingerprintKey());

        assertThrows(HistoryUnusableException.class, this::open);
        assertTrue(Files.notExists(data.fingerprintKey()), "no other key takes its place");

        Files.write(data.fingerprintKey(), key);
        ExposureCase found = investigate(open());
        assertEquals(1, found.id());
        assertEquals(CheckResult.PRESENT, found.progress().current().orElseThrow());
        assertEquals(CheckResult.PRESENT, found.progress().history().orElseThrow());
    }

    @Test
    void refusesTheKeyOfAnotherHistory() throws Exception {
        ApplicationServices.open(folder.resolve("other"));
        Files.copy(folder.resolve("other/fingerprint.key"), folder.resolve("other.key"));
        Files.write(data.fingerprintKey(), Files.readAllBytes(folder.resolve("other.key")));

        assertThrows(HistoryUnusableException.class, this::open);
    }

    @Test
    void createsAKeyWhileNothingWasSavedWithIt() throws Exception {
        Path other = folder.resolve("other");
        ApplicationServices.open(other);
        Files.delete(other.resolve("fingerprint.key"));

        ApplicationServices.open(other);
        ApplicationServices.open(other);
        assertTrue(Files.exists(other.resolve("fingerprint.key")));
    }

    @Test
    void noticesDamageWithoutChangingTheFile() throws Exception {
        byte[] complete = Files.readAllBytes(data.database());
        byte[] inside = complete.clone();
        Arrays.fill(inside, 8_192, 60_000, (byte) 9);
        for (byte[] damaged : new byte[][] {inside, Arrays.copyOf(complete, complete.length / 2),
                new byte[0]}) {
            Files.write(data.database(), damaged);

            assertThrows(HistoryUnusableException.class, this::open);
            assertArrayEquals(damaged, Files.readAllBytes(data.database()));
        }
    }

    @Test
    void keepsTheOldFilesWhenANewHistoryStarts() throws Exception {
        byte[] database = Files.readAllBytes(data.database());
        Files.write(data.fingerprintKey(), new byte[] {1, 2, 3});
        assertThrows(HistoryUnusableException.class, this::open);

        ExposureCase found = investigate(ApplicationServices.startNewHistory(data));

        assertEquals(CheckResult.PRESENT, found.progress().current().orElseThrow());
        try (var files = Files.list(data.path())) {
            Path aside = files.filter(file -> file.getFileName().toString()
                    .startsWith("set-aside-")).findFirst().orElseThrow();
            assertArrayEquals(database, Files.readAllBytes(aside.resolve("leaklens.db")));
            assertEquals(3, Files.size(aside.resolve("fingerprint.key")));
        }
        assertEquals(1, open().cases().findInvestigatedProjects().size());
    }

    private ApplicationServices open() throws Exception {
        return ApplicationServices.open(data.path());
    }

    private ExposureCase investigate(ApplicationServices services) throws Exception {
        services.timelines(ScanOptions.defaults()).investigate(project.toString(),
                new SilentListener(), (finished, total) -> { });
        long id = services.cases().findInvestigatedProjects().getFirst().id();
        var cases = services.cases().findCases(id);
        assertEquals(1, cases.size());
        return cases.getFirst();
    }
}
