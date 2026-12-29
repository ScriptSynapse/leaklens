package com.leaklens.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FileTypesTest {

    @ParameterizedTest
    @CsvSource({
        "App.java, java",
        "CONFIG.YAML, yaml",
        "archive.tar.gz, gz",
        ".env, env",
        ".env.production, env",
        "prod.env, env",
        "Dockerfile, ''",
        "trailing., ''"
    })
    void readsTheTypeFromTheName(String fileName, String expected) {
        assertEquals(expected, FileTypes.extensionOf(Path.of("folder", fileName)));
    }
}
