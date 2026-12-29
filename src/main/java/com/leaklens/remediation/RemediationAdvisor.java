package com.leaklens.remediation;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.leaklens.model.CredentialType;

/** Recommends what to do about an exposed credential. */
public class RemediationAdvisor {

    private static final String MOVE_TO_SECURE_STORAGE = "Keep the new value out of the code. Load "
            + "it from an environment variable or a secret manager.";
    private static final String REVIEW_HISTORY = "If this file was ever committed, the old value "
            + "is still in the Git history. Replacing it is what makes it safe, not deleting the line.";

    /** The first steps for each type. These come first because they stop the old value working. */
    private static final Map<CredentialType, List<String>> FIRST_STEPS = createFirstSteps();

    public List<String> stepsFor(CredentialType type) {
        List<String> steps = new ArrayList<>(FIRST_STEPS.get(type));
        steps.add(MOVE_TO_SECURE_STORAGE);
        steps.add(REVIEW_HISTORY);
        return steps;
    }

    private static Map<CredentialType, List<String>> createFirstSteps() {
        Map<CredentialType, List<String>> steps = new EnumMap<>(CredentialType.class);
        steps.put(CredentialType.PRIVATE_KEY, List.of(
                "Create a new key pair and replace the public key wherever the old one is trusted.",
                "Revoke any certificate that uses the old key."));
        steps.put(CredentialType.CLOUD_ACCESS_KEY, List.of(
                "Deactivate this access key in the cloud console, then create a new one.",
                "Check the cloud activity log for actions you do not recognise.",
                "Give the new key only the permissions it needs."));
        steps.put(CredentialType.DATABASE_PASSWORD, List.of(
                "Change the password of this database account.",
                "Check that the database only accepts connections from expected addresses."));
        steps.put(CredentialType.JWT_SIGNING_SECRET, List.of(
                "Replace the signing secret. Anyone who has it can create valid tokens.",
                "Expect users to sign in again, because existing tokens will stop working."));
        steps.put(CredentialType.API_KEY, List.of(
                "Revoke this key with its provider and create a new one.",
                "Check the provider's usage records for activity you do not recognise."));
        steps.put(CredentialType.PASSWORD, List.of(
                "Change this password everywhere it is used."));
        steps.put(CredentialType.AUTHENTICATION_TOKEN, List.of(
                "Revoke this token with the service that issued it and create a new one.",
                "Give the new token only the permissions it needs, and an expiry date."));
        steps.put(CredentialType.JWT, List.of(
                "End the session this token belongs to, or wait until the token has expired.",
                "Find out why a token was saved in a file. Tokens should be created when needed."));
        steps.put(CredentialType.HIGH_ENTROPY_STRING, List.of(
                "Find out what this value is. It looks random, but it may not be a secret.",
                "If it is a secret, replace it. If not, mark this finding as a false positive."));
        return steps;
    }
}
