package com.leaklens.analysis;

import com.leaklens.model.CredentialType;

/**
 * A likely credential in one version of a file, already reduced to its preview and fingerprint.
 *
 * @param type          kind of credential
 * @param relativePath  file it is in
 * @param lineNumber    line it starts on
 * @param context       what its surroundings say about it
 * @param maskedPreview preview that is safe to show
 * @param fingerprint   keyed fingerprint of its value
 */
public record Exposure(CredentialType type, String relativePath, int lineNumber,
        ContextAssessment context, String maskedPreview, String fingerprint) {
}
