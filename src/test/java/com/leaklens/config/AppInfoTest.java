package com.leaklens.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AppInfoTest {

    @Test
    void knowsTheVersionFromTheBuild() {
        assertTrue(AppInfo.version().matches("\\d+\\.\\d+\\.\\d+(-SNAPSHOT)?"), AppInfo.version());
    }

    /** Development versions must not touch the data of the installed version. */
    @Test
    void recognisesDevelopmentVersions() {
        assertTrue(AppInfo.isDevelopmentVersion("2.1.0-SNAPSHOT"));
        assertTrue(AppInfo.isDevelopmentVersion("unknown"));
        assertFalse(AppInfo.isDevelopmentVersion("2.1.0"));
    }
}
