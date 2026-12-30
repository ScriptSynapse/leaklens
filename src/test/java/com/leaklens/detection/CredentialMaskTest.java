package com.leaklens.detection;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.leaklens.SyntheticSecrets;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;

class CredentialMaskTest {

    @Test
    void showsOnlyThePublicStartOfKnownFormats() {
        assertEquals("ghp_" + Finding.MASK,
                preview(CredentialType.AUTHENTICATION_TOKEN, SyntheticSecrets.GITHUB_TOKEN, true));
        assertEquals("AKIA" + Finding.MASK,
                preview(CredentialType.CLOUD_ACCESS_KEY, SyntheticSecrets.AWS_ACCESS_KEY, true));
        assertEquals("eyJ" + Finding.MASK,
                preview(CredentialType.JWT, SyntheticSecrets.jwt(), true));
    }

    @Test
    void showsNothingOfAPassword() {
        assertEquals(Finding.MASK, preview(CredentialType.PASSWORD, "ab", false));
        // It starts like an API key, but the user may simply have chosen it that way.
        assertEquals(Finding.MASK, preview(CredentialType.DATABASE_PASSWORD, "sk-sunflower", true));
        assertEquals(Finding.MASK, preview(CredentialType.API_KEY, "sk-sunflower", false));
    }

    @Test
    void showsNothingOfAnUnknownFormat() {
        assertEquals(Finding.MASK,
                preview(CredentialType.AUTHENTICATION_TOKEN, "unknown-format-token", true));
    }

    private static String preview(CredentialType type, String value, boolean knownFormat) {
        return CredentialMask.preview(
                new Candidate("test", type, "name", value, 0, value.length(), 80, knownFormat));
    }
}
