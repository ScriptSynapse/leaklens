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

    private final String description;
    private final CredentialType type;
    private final Pattern pattern;
    private final List<String> requiredTexts;
    private final boolean ignoresCase;

    /**
     * @param pattern       expression with a group named "secret" around the credential
     * @param requiredTexts every match contains at least one of these, for example "AKIA". An
     *                      empty list means that there is no such text. Upper and lower case
     *                      are the same if the pattern ignores them too
     */
    public PatternRule(String id, String description, CredentialType type, int baseConfidence, Pattern pattern,
            List<String> requiredTexts) {
        super(id, baseConfidence);
        if (!pattern.namedGroups().containsKey(SECRET_GROUP)) {
            throw new IllegalArgumentException("Pattern needs a group named \"secret\": " + id);
        }
        this.description = description;
        this.type = type;
        this.pattern = pattern;
        this.requiredTexts = List.copyOf(requiredTexts);
        this.ignoresCase = pattern.pattern().startsWith("(?i)");
        if (ignoresCase && !requiredTexts.stream().allMatch(text -> text.matches("[a-z].*"))) {
            throw new IllegalArgumentException("Required texts must start with a lower-case letter "
                    + "if the pattern ignores case: " + id);
        }
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public List<Candidate> detect(SourceText source) {
        // Looking for plain text is much faster than a regular expression, and most files do not
        // contain the required text at all.
        if (!requiredTexts.isEmpty() && requiredTexts.stream()
                .noneMatch(text -> contains(source.content(), text))) {
            return List.of();
        }
        List<Candidate> candidates = new ArrayList<>();
        Matcher matcher = pattern.matcher(source.content());
        while (matcher.find()) {
            String value = matcher.group(SECRET_GROUP);
            if (isPlausible(value)) {
                candidates.add(new Candidate(id(), type, "", value,
                        matcher.start(SECRET_GROUP), matcher.end(SECRET_GROUP), baseConfidence(),
                        true));
            }
        }
        return candidates;
    }

    private boolean contains(String content, String text) {
        if (!ignoresCase) {
            return content.contains(text);
        }
        char first = text.charAt(0);
        int last = content.length() - text.length();
        for (int i = 0; i <= last; i++) {
            // Setting this bit turns an upper-case letter into the lower-case one.
            if ((content.charAt(i) | 0x20) == first
                    && content.regionMatches(true, i, text, 0, text.length())) {
                return true;
            }
        }
        return false;
    }

    /** Subclasses override this to add checks that a regular expression cannot express. */
    protected boolean isPlausible(String value) {
        return true;
    }
}
