package com.leaklens.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class FormatsTest {

    @Test
    void formatsDurations() {
        assertEquals("under 1 s", Formats.duration(Duration.ofMillis(999)));
        assertEquals("59 s", Formats.duration(Duration.ofSeconds(59)));
        assertEquals("2 min 5 s", Formats.duration(Duration.ofSeconds(125)));
    }

    @Test
    void formatsCounts() {
        assertEquals("0 files", Formats.count(0, "file"));
        assertEquals("1 file", Formats.count(1, "file"));
        assertEquals("12,345 files", Formats.count(12_345, "file"));
    }
}
