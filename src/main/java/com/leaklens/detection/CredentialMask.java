package com.leaklens.detection;

import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;

/**
 * Creates a preview that is safe to store and show, such as {@code ghp_••••••••}.
 *
 * <p>Only the public start of a known format is shown. It is the same for everyone, so it says
 * what kind of credential was found and nothing about this one. The number of dots is always the
 * same too, because the length of a password is a clue.
 */
public final class CredentialMask {

    private static final Pattern PUBLIC_START = Pattern.compile("AKIA|ASIA|AIza|[sr]k_(?:live|test)_"
            + "|sk-|gh[pousr]_|github_pat_|glpat-|xox[abprs]-|eyJ");

    /** A password is chosen freely, so if it starts like a known format, that is part of it. */
    private static final Set<CredentialType> TYPES_WITH_PUBLIC_START =
            EnumSet.of(CredentialType.CLOUD_ACCESS_KEY, CredentialType.API_KEY,
                    CredentialType.AUTHENTICATION_TOKEN, CredentialType.JWT);

    private CredentialMask() {
    }

    public static String preview(Candidate candidate) {
        if (candidate.knownFormat() && TYPES_WITH_PUBLIC_START.contains(candidate.type())) {
            Matcher start = PUBLIC_START.matcher(candidate.value());
            if (start.lookingAt()) {
                return start.group() + Finding.MASK;
            }
        }
        return Finding.MASK;
    }
}
