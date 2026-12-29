package com.leaklens.detection;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import com.leaklens.model.CredentialType;

/** Decides whether a variable name suggests that its value is a credential. */
public class SensitiveNames {

    private static final Pattern PUNCTUATION = Pattern.compile("[^a-z0-9]");

    /** An EnumMap checks types in declaration order, so specific types come before PASSWORD. */
    private final Map<CredentialType, Pattern> patterns;
    private final Pattern excluded;

    SensitiveNames(Map<CredentialType, Pattern> patterns, Pattern excluded) {
        this.patterns = new EnumMap<>(patterns);
        this.excluded = excluded;
    }

    public Optional<CredentialType> classify(String variableName) {
        String name = normalise(variableName);
        if (excluded.matcher(name).find()) {
            return Optional.empty();
        }
        return patterns.entrySet().stream()
                .filter(entry -> entry.getValue().matcher(name).find())
                .map(Map.Entry::getKey)
                .findFirst();
    }

    /** Makes DB_PASSWORD, db.password and dbPassword identical. */
    public static String normalise(String name) {
        return PUNCTUATION.matcher(name.toLowerCase(Locale.ROOT)).replaceAll("");
    }
}
