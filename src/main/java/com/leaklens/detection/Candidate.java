package com.leaklens.detection;

import com.leaklens.model.CredentialType;

/**
 * A value that might be a credential, before its context is considered.
 *
 * <p>This is the only type that holds a detected value. It exists briefly in memory and must
 * never be stored, logged or displayed.
 *
 * @param type           suspected kind of credential
 * @param variableName   name the value is assigned to, or an empty string
 * @param value          the detected value
 * @param start          position where the match begins in the text
 * @param end            position just after the match
 * @param baseConfidence confidence from the rule alone, from 0 to 100
 * @param knownFormat    whether the value has a recognised credential format
 */
public record Candidate(CredentialType type, String variableName, String value, int start, int end,
        int baseConfidence, boolean knownFormat) {

    /** A record normally prints every field. This version hides the value and its name. */
    @Override
    public String toString() {
        return "Candidate[type=" + type + ", start=" + start + ", value=<hidden>]";
    }
}
