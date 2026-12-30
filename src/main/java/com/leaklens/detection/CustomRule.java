package com.leaklens.detection;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.google.re2j.Matcher;
import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;
import com.leaklens.model.CredentialType;
import com.leaklens.scanner.SourceText;

/**
 * Recognises credentials with an expression from the configuration of a project.
 *
 * <p>The project is not trusted. RE2/J never tries the same text again and again as Java's own
 * expressions can, but one search for each match may still read the file to its end. So the time
 * for one file is limited too.
 */
public final class CustomRule extends DetectionRule {

    public static final String ID_PREFIX = "custom.";
    /** An own format is specific, but nobody has checked the expression. */
    static final int CONFIDENCE = 80;

    private static final int MAXIMUM_LENGTH = 1_000;
    /** Steps in the compiled expression. The time for each character grows with them. */
    private static final int MAXIMUM_SIZE = 2_000;
    private static final int MAXIMUM_MATCHES = 10_000;
    private static final Duration TIME = Duration.ofSeconds(20);

    private final String description;
    private final CredentialType type;
    private final Pattern pattern;
    private final Duration time;

    /** @throws IllegalArgumentException if the expression cannot be used. The message says why */
    public CustomRule(String id, String description, CredentialType type, String expression) {
        this(id, description, type, expression, TIME);
    }

    /** Lets tests use a shorter time. */
    CustomRule(String id, String description, CredentialType type, String expression,
            Duration time) {
        super(id, CONFIDENCE);
        this.description = description;
        this.type = type;
        this.pattern = compile(expression);
        this.time = time;
    }

    private static Pattern compile(String expression) {
        if (expression.length() > MAXIMUM_LENGTH) {
            throw new IllegalArgumentException("it is longer than " + MAXIMUM_LENGTH + " characters");
        }
        Pattern pattern;
        try {
            pattern = Pattern.compile(expression);
        } catch (PatternSyntaxException e) {
            // The text of the error quotes the expression.
            throw new IllegalArgumentException("it is not a valid RE2 expression. Look-around and "
                    + "references to groups are not supported");
        }
        if (!pattern.namedGroups().containsKey(PatternRule.SECRET_GROUP)) {
            throw new IllegalArgumentException("it needs a group (?P<secret>...) around the "
                    + "credential");
        }
        if (pattern.programSize() > MAXIMUM_SIZE) {
            throw new IllegalArgumentException("it is too complex. Use smaller numbers in {...}");
        }
        if (pattern.matcher("").find()) {
            throw new IllegalArgumentException("it also matches nothing at all");
        }
        return pattern;
    }

    /** Returns everything that decides what this rule finds. */
    String definition() {
        return id() + "\n" + type + "\n" + pattern.pattern().length() + "\n" + pattern.pattern();
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public List<Candidate> detect(SourceText source) {
        List<Candidate> candidates = new ArrayList<>();
        Matcher matcher = pattern.matcher(new LimitedText(source.content()));
        while (matcher.find()) {
            int start = matcher.start(PatternRule.SECRET_GROUP);
            int end = matcher.end(PatternRule.SECRET_GROUP);
            if (start < 0 || start == end) {
                continue; // The group is in a part of the expression that was not needed.
            }
            if (candidates.size() == MAXIMUM_MATCHES) {
                throw new CustomRuleException("The rule " + id() + " matches more than "
                        + MAXIMUM_MATCHES + " times in one file.");
            }
            candidates.add(new Candidate(id(), type, "", source.content().substring(start, end),
                    start, end, baseConfidence(), true));
        }
        return candidates;
    }

    /** A text that can no longer be read when the time is over or the scan is cancelled. */
    private final class LimitedText implements CharSequence {

        private static final int CHECK_EVERY = 4096;

        private final String text;
        private final long deadline = System.nanoTime() + time.toNanos();
        private int reads;

        private LimitedText(String text) {
            this.text = text;
        }

        @Override
        public char charAt(int index) {
            if (++reads % CHECK_EVERY == 0) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new CustomRuleException("The scan was cancelled.");
                }
                if (System.nanoTime() - deadline > 0) {
                    throw new CustomRuleException("The rule " + id() + " needs more than "
                            + time.toSeconds() + " seconds for one file.");
                }
            }
            return text.charAt(index);
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return text.subSequence(start, end);
        }

        /** Not the text, so that nothing can print it by mistake. */
        @Override
        public String toString() {
            return "LimitedText[<hidden>]";
        }
    }
}
