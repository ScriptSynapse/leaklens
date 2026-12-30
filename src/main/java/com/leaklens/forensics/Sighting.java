package com.leaklens.forensics;

import com.leaklens.model.CredentialType;

/**
 * A credential in one version of a file.
 *
 * @param byValue whether it was only recognised because its value was already known
 */
record Sighting(String fingerprint, CredentialType type, String maskedPreview, int lineNumber,
        boolean byValue) {
}
