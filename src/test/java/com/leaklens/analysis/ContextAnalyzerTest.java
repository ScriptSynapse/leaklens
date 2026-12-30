package com.leaklens.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.leaklens.SyntheticSecrets;
import com.leaklens.TestSources;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.scanner.SourceText;

class ContextAnalyzerTest {

    private final DetectionEngine engine = DetectionEngine.createDefault();
    private final ContextAnalyzer analyzer = new ContextAnalyzer();

    @Test
    void trustsARandomValueMoreThanAWordValue() {
        int random = confidence("a.yml", "password: " + SyntheticSecrets.RANDOM_TEXT);
        int word = confidence("a.yml", "password: sunflower");
        int common = confidence("a.yml", "password: changeme");

        assertEquals(80, random);
        assertEquals(60, word);
        assertEquals(30, common);
    }

    @Test
    void isLessConfidentInTestFiles() {
        String line = "password: sunflower";

        assertEquals(confidence("app.yml", line) - 15, confidence("tests/app.yml", line));
    }

    @Test
    void noticesConnectionDetailsNearby() {
        ContextAssessment assessment = analyse("a.yml", "host: db1\npassword: sunflower").orElseThrow();

        assertTrue(assessment.connectionNearby());
        assertEquals(65, assessment.confidence());
    }

    @Test
    void doubtsAValueThatRepeatsItsName() {
        assertEquals(30, confidence("App.java", "password = \"Password\""));
    }

    @Test
    void ignoresReferencesPlaceholdersAndChecksums() {
        assertTrue(analyse("a.yml", "password: ${DB_PASSWORD}").isEmpty());
        assertTrue(analyse("a.yml", "password: your-password-here").isEmpty());
        assertTrue(analyse("a.json", "{\"commitId\": \"" + SyntheticSecrets.RANDOM_TEXT + "\"}").isEmpty());
    }

    @Test
    void neverRepeatsTheValueInItsReasons() {
        ContextAssessment assessment =
                analyse("a.yml", "password: " + SyntheticSecrets.RANDOM_TEXT).orElseThrow();

        assertFalse(assessment.toString().contains(SyntheticSecrets.RANDOM_TEXT));
    }

    private int confidence(String file, String content) {
        return analyse(file, content).orElseThrow().confidence();
    }

    private Optional<ContextAssessment> analyse(String file, String content) {
        SourceText source = TestSources.source(file, content);
        return analyzer.analyze(engine.detect(source).getFirst(), source,
                new ConnectionWords(source.content()));
    }
}
