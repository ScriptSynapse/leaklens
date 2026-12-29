package com.leaklens.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SeverityTest {

    @ParameterizedTest
    @CsvSource({
        "100, CRITICAL", "80, CRITICAL",
        "79, HIGH", "60, HIGH",
        "59, MEDIUM", "40, MEDIUM",
        "39, LOW", "20, LOW",
        "19, INFORMATIONAL", "0, INFORMATIONAL"
    })
    void mapsBothEdgesOfEveryBand(int score, Severity expected) {
        assertEquals(expected, Severity.fromScore(score));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 101})
    void rejectsScoresOutsideTheRange(int score) {
        assertThrows(IllegalArgumentException.class, () -> Severity.fromScore(score));
    }
}
