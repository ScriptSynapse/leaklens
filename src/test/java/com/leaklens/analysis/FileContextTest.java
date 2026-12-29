package com.leaklens.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.leaklens.TestSources;

class FileContextTest {

    @ParameterizedTest
    @CsvSource({
        "src/main/App.java, SOURCE_CODE",
        "src/test/java/App.java, TEST_OR_EXAMPLE",
        "src/AppTest.java, TEST_OR_EXAMPLE",
        "test_login.py, TEST_OR_EXAMPLE",
        "web/login.spec.ts, TEST_OR_EXAMPLE",
        ".env.example, TEST_OR_EXAMPLE",
        ".env, ENVIRONMENT",
        ".env.production, PRODUCTION",
        "deploy/prod/app.yml, PRODUCTION",
        "src/product/App.java, SOURCE_CODE",
        "src/Latest.java, SOURCE_CODE",
        "config/app.yml, CONFIGURATION",
        "notes.txt, PLAIN_TEXT"
    })
    void judgesTheRoleOfAFile(String path, FileContext expected) {
        assertEquals(expected, FileContext.of(TestSources.source(path, "").file()));
    }
}
