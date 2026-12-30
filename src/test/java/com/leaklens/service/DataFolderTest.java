package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticProjects;
import com.leaklens.config.Settings;
import com.leaklens.config.Theme;
import com.leaklens.exception.DatabaseException;
import com.leaklens.model.ScanChange;
import com.leaklens.model.ScanComparison;
import com.leaklens.scanner.ScanOptions;

class DataFolderTest {

    @TempDir
    private Path folder;
    private DataFolder earlier;
    private DataFolder current;
    private Path project;

    @BeforeEach
    void createEarlierData() throws Exception {
        earlier = new DataFolder(folder.resolve("earlier"));
        current = new DataFolder(folder.resolve("current"));
        project = SyntheticProjects.copy("online-shop", folder);
        ApplicationServices services = ApplicationServices.open(earlier.path());
        services.settings().save(Settings.defaults().withTheme(Theme.LIGHT));
        run(services);
    }

    @Test
    void copiesEverythingAndStillRecognisesOldFindings() throws Exception {
        byte[] database = Files.readAllBytes(earlier.database());

        ApplicationServices services = ApplicationServices.open(current, earlier);

        assertEquals(1, services.history().findRecentScans(10).size());
        assertEquals(Theme.LIGHT, services.settings().current().theme());
        // Only the copied key gives the same secrets the same fingerprints.
        ScanComparison changes = run(services).changes().orElseThrow();
        assertEquals(0, changes.count(ScanChange.NEW));
        assertTrue(changes.count(ScanChange.UNCHANGED) > 0);
        assertArrayEquals(database, Files.readAllBytes(earlier.database()));
    }

    @Test
    void copiesOnlyTheFirstTime() throws Exception {
        run(ApplicationServices.open(current, earlier));

        assertEquals(2, ApplicationServices.open(current, earlier)
                .history().findRecentScans(10).size());
    }

    @Test
    void startsEmptyWithoutEarlierData() throws Exception {
        ApplicationServices services = ApplicationServices.open(current,
                new DataFolder(folder.resolve("missing")));

        assertTrue(services.history().findRecentScans(10).isEmpty());
        assertFalse(Files.exists(folder.resolve("missing")));
    }

    /** Starting with an empty history would look as if everything was lost. */
    @Test
    void explainsEarlierDataThatCannotBeCopied() throws Exception {
        Files.writeString(earlier.database(), "not a database ".repeat(99));

        DatabaseException error = assertThrows(DatabaseException.class,
                () -> ApplicationServices.open(current, earlier));

        assertTrue(error.getMessage().contains("could not be copied"));
        assertFalse(Files.exists(current.database()), "the next start tries again");
    }

    private ScanRunner.Outcome run(ApplicationServices services) throws Exception {
        return services.scanRunner(ScanOptions.defaults())
                .run(project.toString(), new SilentListener(), () -> { });
    }

    @Test
    void usesTheFolderThatWindowsReservesForAStoreApp() throws Exception {
        Path reserved = Files.createDirectories(
                folder.resolve("Packages/12345.LEAKLENS_8wekyb3d8bbwe/LocalState"));
        String apps = "C:\\Program Files\\WindowsApps\\";

        assertEquals(new DataFolder(reserved), DataFolder.ofStore(folder,
                apps + "12345.LEAKLENS_2.1.1.0_x64__8wekyb3d8bbwe\\LEAKLENS.exe").orElseThrow());
        for (String other : new String[] {null, "C:\\LEAKLENS.exe", "C:\\Programs\\LEAKLENS\\x.exe",
                apps + "Other_2.1.1.0_x64__8wekyb3d8bbwe\\LEAKLENS.exe"}) {
            assertTrue(DataFolder.ofStore(folder, other).isEmpty(), "not the Store edition");
        }
    }
}
