package com.leaklens.analysis;

import com.leaklens.model.CredentialType;

/**
 * What is already known about a credential that is searched for by its value.
 *
 * @param type          kind of credential
 * @param maskedPreview preview that is safe to show
 */
public record KnownCredential(CredentialType type, String maskedPreview) {
}
