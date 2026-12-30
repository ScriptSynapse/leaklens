package com.leaklens;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

/**
 * Keeps the parts of the program separate, by looking for package names in the compiled classes.
 */
class ArchitectureTest {

    private static final String BASE = "com/leaklens/";

    @Test
    void onlyTheUserInterfaceUsesJavaFx() throws Exception {
        assertEquals(List.of(), classesThatMention("javafx/", name -> !isUserInterface(name)));
        assertEquals(List.of(), classesThatMention(BASE + "controller/",
                name -> !isUserInterface(name)));
    }

    @Test
    void theCommandLineDoesNotUseTheScanHistory() throws Exception {
        for (String part : List.of("database/", "service/ApplicationServices", "service/DataFolder")) {
            assertEquals(List.of(), classesThatMention(BASE + part, name -> name.startsWith("project/")
                    || name.startsWith("output/") || name.startsWith("cli/")));
        }
    }

    /** Makes sure that the search itself works. */
    @Test
    void recognisesAClassThatUsesJavaFx() throws Exception {
        assertTrue(classesThatMention("javafx/", name -> true).contains("LeakLensApp.class"));
    }

    private static boolean isUserInterface(String name) {
        return name.startsWith("controller/") || !name.contains("/");
    }

    private static List<String> classesThatMention(String text, Predicate<String> selection)
            throws IOException, URISyntaxException {
        Path root = Path.of(Main.class.getResource("Main.class").toURI()).getParent();
        try (var files = Files.walk(root)) {
            List<Path> classes = files.filter(file -> file.toString().endsWith(".class")).toList();
            assertTrue(classes.size() > 100, "the compiled classes were found");
            List<String> found = new ArrayList<>();
            for (Path file : classes) {
                String name = root.relativize(file).toString().replace('\\', '/');
                if (selection.test(name) && new String(Files.readAllBytes(file),
                        StandardCharsets.ISO_8859_1).contains(text)) {
                    found.add(name);
                }
            }
            return found;
        }
    }
}
