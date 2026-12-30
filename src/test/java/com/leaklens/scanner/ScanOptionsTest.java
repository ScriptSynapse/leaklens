package com.leaklens.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

class ScanOptionsTest {

    @Test
    void defaultsCoverEveryRequiredExtension() {
        Set<String> required = Set.of("java", "py", "js", "ts", "json", "xml", "yaml", "yml",
                "properties", "env", "config", "txt");

        assertEquals(required, ScanOptions.defaults().extensions());
    }

    @Test
    void theListForDevelopersOnlyAddsTypes() {
        ScanOptions options = ScanOptions.forDevelopers();

        assertTrue(options.extensions().containsAll(ScanOptions.defaults().extensions()));
        assertTrue(options.includesExtension("go"));
        assertEquals(ScanOptions.defaults().excludedDirectories(), options.excludedDirectories());
    }

    @Test
    void ignoresCaseAndLeadingDots() {
        ScanOptions options = new ScanOptions(Set.of(".Java", "java"), Set.of("Build"), 10);

        assertEquals(Set.of("java"), options.extensions());
        assertTrue(options.includesExtension("JAVA"));
        assertTrue(options.excludesDirectory("BUILD"));
    }

    @Test
    void rejectsInvalidSettings() {
        assertThrows(IllegalArgumentException.class, () -> new ScanOptions(Set.of(), Set.of(), 10));
        assertThrows(IllegalArgumentException.class, () -> new ScanOptions(Set.of("."), Set.of(), 10));
        assertThrows(IllegalArgumentException.class, () -> new ScanOptions(Set.of("java"), Set.of(), 0));
    }
}
