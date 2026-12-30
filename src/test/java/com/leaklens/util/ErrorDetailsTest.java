package com.leaklens.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.leaklens.SyntheticSecrets;

class ErrorDetailsTest {

    @Test
    void namesTheErrorsAndPlacesButNeverTheirMessages() {
        Exception cause = new NumberFormatException("For input: " + SyntheticSecrets.RANDOM_TEXT);

        String details = ErrorDetails.describe(new IllegalStateException(cause.toString(), cause));

        assertTrue(details.startsWith("java.lang.IllegalStateException"));
        assertTrue(details.contains("Caused by java.lang.NumberFormatException"));
        assertTrue(details.contains("ErrorDetailsTest.java"));
        assertFalse(details.contains(SyntheticSecrets.RANDOM_TEXT));
        assertFalse(details.contains("For input"));
    }

    /** Such an error has thousands of lines, and its causes can even point at each other. */
    @Test
    void staysShortForEndlessErrors() {
        Exception first = new Exception();
        Exception second = new Exception(first);
        first.initCause(second);

        assertTrue(ErrorDetails.describe(first).lines().count() < 150);
        try {
            callItself(0);
        } catch (StackOverflowError e) {
            assertTrue(ErrorDetails.describe(e).lines().count() < 50);
        }
    }

    private static int callItself(int depth) {
        return callItself(depth + 1) + 1;
    }
}
