package com.leaklens.detection;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.model.CredentialType;

class SensitiveNamesTest {

    private final SensitiveNames names = PatternCatalog.loadDefault().createSensitiveNames();

    @ParameterizedTest
    @CsvSource({
        "DB_PASSWORD, DATABASE_PASSWORD",
        "spring.datasource.password, DATABASE_PASSWORD",
        "MYSQL_ROOT_PASSWORD, DATABASE_PASSWORD",
        "jwtSecret, JWT_SIGNING_SECRET",
        "jwt.secret-key, JWT_SIGNING_SECRET",
        "AWS_SECRET_ACCESS_KEY, CLOUD_ACCESS_KEY",
        "STRIPE_API_KEY, API_KEY",
        "API_KEY_BACKUP, API_KEY",
        "clientSecret, AUTHENTICATION_TOKEN",
        "sessionToken, AUTHENTICATION_TOKEN",
        "smtp_password, PASSWORD"
    })
    void recognisesCredentialNames(String name, CredentialType expected) {
        assertEquals(Optional.of(expected), names.classify(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"timeout", "passwordLabel", "password_hash", "tokenUrl", "apiKeyName",
        "tokenizer", "bypass"})
    void ignoresHarmlessNames(String name) {
        assertEquals(Optional.empty(), names.classify(name));
    }
}
