package com.leaklens.model;

/** Kinds of credential that LEAKLENS looks for. */
public enum CredentialType {

    PRIVATE_KEY("Private key", 30),
    CLOUD_ACCESS_KEY("Cloud access key", 30),
    DATABASE_PASSWORD("Database password", 27),
    JWT_SIGNING_SECRET("JWT signing secret", 27),
    API_KEY("API key", 24),
    PASSWORD("Password", 22),
    AUTHENTICATION_TOKEN("Authentication token", 22),
    JWT("JWT token", 18),
    HIGH_ENTROPY_STRING("Suspicious high-entropy string", 5);

    /** Highest number of risk points that any type can contribute. */
    public static final int MAXIMUM_IMPACT = 30;

    private final String displayName;
    private final int impact;

    CredentialType(String displayName, int impact) {
        this.displayName = displayName;
        this.impact = impact;
    }

    public String displayName() {
        return displayName;
    }

    /** Estimated damage if a credential of this type is misused, from 0 to 30. */
    public int impact() {
        return impact;
    }
}
