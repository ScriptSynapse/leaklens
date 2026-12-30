package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticProjects;
import com.leaklens.model.ScanResult;
import com.leaklens.model.SkipReason;

/** Checks detection on complete projects: what is found, and just as important, what is not. */
class SyntheticProjectsTest {

    @TempDir
    private Path folder;

    @Test
    void findsEveryMistakeInTheOnlineShop() throws Exception {
        ScanResult result = scan("online-shop");

        assertEquals(List.of(
                "CRITICAL API_KEY .env.production:5",
                "CRITICAL CLOUD_ACCESS_KEY src/main/java/shop/StorageClient.java:6",
                "HIGH API_KEY web/config.js:3",
                "HIGH DATABASE_PASSWORD .env.production:4",
                "HIGH DATABASE_PASSWORD scripts/backup.py:3",
                "HIGH DATABASE_PASSWORD scripts/backup.py:4",
                "HIGH JWT_SIGNING_SECRET src/main/resources/application.yml:10",
                "HIGH PASSWORD src/main/resources/application.yml:8",
                "HIGH PRIVATE_KEY keys/deploy.txt:1",
                "LOW HIGH_ENTROPY_STRING web/config.js:6",
                "MEDIUM PASSWORD src/test/java/shop/LoginTest.java:5"), result.findings().stream()
                .map(finding -> finding.getSeverity() + " " + finding.getType() + " "
                        + finding.getRelativePath() + ":" + finding.getLineNumber())
                .sorted().toList());
        assertEquals(Map.of(SkipReason.EXCLUDED_DIRECTORY, 1, SkipReason.UNSUPPORTED_TYPE, 1),
                result.discovery().countBySkipReason());
    }

    @Test
    void findsNothingInAProjectWithoutMistakes() throws Exception {
        ScanResult result = scan("secure-service");

        assertEquals(List.of(), result.findings().stream()
                .map(finding -> finding.getRelativePath() + ":" + finding.getLineNumber()).toList());
        assertEquals(5, result.discovery().files().size());
    }

    private ScanResult scan(String name) throws Exception {
        return ApplicationServices.open(folder.resolve("data")).scans()
                .scan(SyntheticProjects.copy(name, folder), new SilentListener());
    }
}
