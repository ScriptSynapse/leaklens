package com.leaklens.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class ConnectionWordsTest {

    @Test
    void looksOnlyNearbyAndOnlyAtWholeWords() {
        ConnectionWords words = new ConnectionWords("host" + "-".repeat(600) + "SECRETlogin");

        assertTrue(words.near(100, 101));
        assertFalse(words.near(205, 206), "the word starts more than 200 characters before");
        assertTrue(words.near(604, 610));
        assertFalse(words.near(2, 100), "only a part of the word is before the credential");
    }

    /** Searching around every credential is slow, but obviously right. */
    @Test
    void agreesWithASearchAroundEveryPosition() {
        Pattern pattern = Pattern.compile(
                "(?i)host|user|endpoint|jdbc|login|authoriz|connect|[a-z]://");
        List<String> parts = List.of("host", "User", "jdbc", "log", "in", "a://", "://", "connec",
                "t", " ", "-".repeat(150), "x", "authoriz", "endpoint");
        Random random = new Random(7);
        for (int round = 0; round < 200; round++) {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < 30; i++) {
                text.append(parts.get(random.nextInt(parts.size())));
            }
            ConnectionWords words = new ConnectionWords(text.toString());
            for (int i = 0; i < 50; i++) {
                int start = random.nextInt(text.length());
                int end = start + random.nextInt(text.length() - start + 1);
                boolean expected = pattern.matcher(
                        text.substring(Math.max(0, start - 200), start)).find()
                        || pattern.matcher(
                                text.substring(end, Math.min(text.length(), end + 200))).find();
                assertEquals(expected, words.near(start, end));
            }
        }
    }
}
