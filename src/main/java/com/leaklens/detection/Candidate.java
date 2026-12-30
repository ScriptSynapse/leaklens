package com.leaklens.detection;

import com.leaklens.model.CredentialType;

/**
 * A value that might be a credential, before its context is considered.
 *
 * <p>This is the only type that holds a detected value. It exists briefly in memory and must
 * never be stored, logged or displayed.
 *
 * @param ruleId         rule that found it
 * @param type           suspected kind of credential
 * @param variableName   name the value is assigned to, or an empty string
 * @param value          the detected value
 * @param start          position where the match begins in the text
 * @param end            position just after the match
 * @param baseConfidence confidence from the rule alone, from 0 to 100
 * @param knownFormat    whether the value has a recognised credential format
 * @param place          full name that the match belongs to, such as spring.datasource.password,
 *                       or an empty string. It tells matches in one file apart
 */
public record Candidate(String ruleId, CredentialType type, String variableName, String value, int start, int end,
        int baseConfidence, boolean knownFormat, String place) {

    /** A match whose place is not known yet. {@link DetectionEngine} adds it. */
    Candidate(String ruleId, CredentialType type, String variableName, String value, int start,
            int end, int baseConfidence, boolean knownFormat) {
        this(ruleId, type, variableName, value, start, end, baseConfidence, knownFormat, "");
    }

    Candidate at(String newPlace) {
        return new Candidate(ruleId, type, variableName, value, start, end, baseConfidence,
                knownFormat, newPlace);
    }

    /** A record normally prints every field. This version hides the value and its name. */
    @Override
    public String toString() {
        return "Candidate[rule=" + ruleId + ", type=" + type + ", start=" + start + ", value=<hidden>]";
    }
}
