package com.leaklens.config;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AppInfoTest {

    @Test
    void knowsTheVersionFromTheBuild() {
        assertTrue(AppInfo.version().matches("\\d+\\.\\d+\\.\\d+(-SNAPSHOT)?"), AppInfo.version());
    }
}
