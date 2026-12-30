package com.leaklens.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PathExclusionsTest {

    @ParameterizedTest
    @CsvSource({
        "a.json,          a.json,             true",
        "a.json,          deep/down/a.json,   true",
        "*.json,          docs/a.json,        true",
        "*.json,          docs/a.yml,         false",
        "docs/*.json,     docs/a.json,        true",
        "docs/*.json,     docs/sub/a.json,    false",
        "docs/*.json,     other/docs/a.json,  false",
        "docs/**/*.json,  docs/a.json,        true",
        "docs/**/*.json,  docs/x/y/a.json,    true",
        "docs/**,         docs,               true",
        "docs/**,         docs/x/a.json,      true",
        "docs/,           docs,               true",
        "docs/,           web/docs,           true",
        "./docs/a.json,   docs/a.json,        true",
        "docs\\a.json,    docs/a.json,        true",
        "'my docs/*',     my docs/a.json,     true",
        "a?.json,         ab.json,            true",
        "a?.json,         a.json,             false",
        "a*b*c,           a-b-b-c,            true",
        "a*b*c,           a-c-b,              false",
        "a.json,          A.JSON,             false",
        "a.json,          aXjson,             false",
        "a[b].json,       a[b].json,          true"
    })
    void matchesPaths(String pattern, String path, boolean expected) {
        assertEquals(expected, PathExclusions.of(List.of(pattern)).matchesFile(path));
        assertEquals(expected, PathExclusions.of(List.of(pattern)).matchesFolder(path));
    }

    /** Otherwise a project could pass because nothing was examined. */
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "*", "**", "**/*", "*/**/?", ".", "./", "/etc", "C:/x", "C:\\x",
        "../other", "a/../../b"})
    void refusesPatternsThatAreTooWideOrLeaveTheFolder(String pattern) {
        assertThrows(IllegalArgumentException.class, () -> PathExclusions.of(List.of(pattern)));
    }

    @Test
    void excludesNothingByDefault() {
        assertFalse(PathExclusions.NONE.matchesFile("a.json"));
    }

    @Test
    void staysFastOnHostileInput() {
        String stars = "*a".repeat(240) + "b";
        String folders = "**/a/".repeat(90) + "b";

        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            assertFalse(PathExclusions.of(List.of(stars)).matchesFile("a".repeat(30_000)));
            assertFalse(PathExclusions.of(List.of(folders)).matchesFile("a/".repeat(15_000) + "c"));
        });
    }
}
