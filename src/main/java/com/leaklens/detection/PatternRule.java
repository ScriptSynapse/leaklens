package com.leaklens.detection;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.leaklens.model.CredentialType;
import com.leaklens.scanner.SourceText;

/** Recognises credentials by their own format, using a regular expression. */
public class PatternRule extends DetectionRule {

    static final String SECRET_GROUP = "secret";

    private final CredentialType type;
    private final Pattern pattern;

    /** @param pattern expression with a group named "secret" around the credential */
    public PatternRule(String id, CredentialType type, int baseConfidence, Pattern pattern) {
        super(id, baseConfidence);
        if (!pattern.namedGroups().containsKey(SECRET_GROUP)) {
            throw new IllegalArgumentException("Pattern needs a group named \"secret\": " + id);
        }
        this.type = type;
        this.pattern = pattern;
    }

    @Override
    public List<Candidate> detect(SourceText source) {
        List<Candidate> candidates = new ArrayList<>();
        Matcher matcher = pattern.matcher(source.content());
        while (matcher.find()) {
            String value = matcher.group(SECRET_GROUP);
            if (isPlausible(value)) {
                candidates.add(new Candidate(type, "", value, matcher.start(SECRET_GROUP),
                        matcher.end(SECRET_GROUP), baseConfidence(), true));
            }
        }
        return candidates;
    }

    /** Subclasses override this to add checks that a regular expression cannot express. */
    protected boolean isPlausible(String value) {
        return true;
    }
}
