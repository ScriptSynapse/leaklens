package com.leaklens.model;

/** Kinds of credential that LEAKLENS looks for. */
public enum CredentialType {

    API_KEY("API key"),
    DATABASE_PASSWORD("Database password"),
    CLOUD_ACCESS_KEY("Cloud access key"),
    JWT("JWT token"),
    PRIVATE_KEY("Private key"),
    AUTHENTICATION_TOKEN("Authentication token"),
    HIGH_ENTROPY_STRING("Suspicious high-entropy string");

    private final String displayName;

    CredentialType(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
