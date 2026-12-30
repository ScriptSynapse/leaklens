package com.leaklens.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.leaklens.exception.SettingsException;

class SettingsTest {

    @TempDir
    private Path folder;

    @Test
    void understandsDifferentWaysOfWritingLists() throws Exception {
        Settings settings = Settings.parse(" .java, *.PY;env\nenv ", "Build,\n my folder ,,", " 5 ",
                folder.toString(), Theme.DARK);

        assertEquals(Set.of("java", "py", "env"), settings.scanOptions().extensions());
        assertEquals(Set.of("build", "my folder"), settings.scanOptions().excludedDirectories());
        assertEquals(5L * 1024 * 1024, settings.scanOptions().maxFileSizeBytes());
    }

    @ParameterizedTest
    @CsvSource({"'', build, 5", "a/b, build, 5", "java, C:\\build, 5", "java, build, 0",
            "java, build, 21", "java, build, five", "java, build, ''"})
    void explainsInvalidValues(String extensions, String folders, String size) {
        SettingsException problem = assertThrows(SettingsException.class,
                () -> Settings.parse(extensions, folders, size, folder.toString(), Theme.DARK));

        assertTrue(problem.suggestion().startsWith("Enter"));
    }

    @Test
    void rejectsAReportFolderWithoutAFullPath() {
        for (String path : new String[] {"", "reports", "bad\0path"}) {
            assertThrows(SettingsException.class, () -> Settings.parse("java", "", "5", path, Theme.DARK));
        }
    }

    @Test
    void remembersSettingsAfterARestart() throws Exception {
        Path file = folder.resolve("settings.properties");
        Settings settings = Settings.parse("java ü", "", "7", folder.resolve("Bücher").toString(),
                Theme.LIGHT);

        new SettingsStore(file).save(settings);

        SettingsStore restarted = new SettingsStore(file);
        assertEquals(settings, restarted.current());
        assertTrue(restarted.problem().isEmpty());
    }

    @Test
    void usesDefaultsIfTheFileIsDamaged() throws Exception {
        for (String content : new String[] {"", "scan.extensions=\\u00zz", "scan.extensions=java"}) {
            Path file = Files.writeString(folder.resolve("settings.properties"), content);

            SettingsStore store = new SettingsStore(file);

            assertEquals(Settings.defaults(), store.current());
            assertTrue(store.problem().isPresent());
        }
    }

    @Test
    void keepsSettingsFromBeforeThemesExisted() throws Exception {
        Path file = folder.resolve("settings.properties");
        new SettingsStore(file).save(Settings.parse("java", "", "7", folder.toString(), Theme.LIGHT));
        String saved = Files.readString(file);

        for (String theme : new String[] {"", "interface.theme=purple"}) {
            Files.writeString(file, saved.replace("interface.theme=light", theme));
            SettingsStore store = new SettingsStore(file);

            assertTrue(store.problem().isEmpty());
            assertEquals("7", store.current().megabytesText());
            assertEquals(Theme.DARK, store.current().theme());
        }
    }
}
