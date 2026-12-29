package com.leaklens.analysis;

import java.util.Locale;
import java.util.regex.Pattern;

/** What a detected value appears to be. */
public enum ValueKind {

    /** Points to a secret stored elsewhere, such as ${DB_PASSWORD}. This is good practice. */
    REFERENCE,
    /** Stands in for a value that someone should fill in, such as your-api-key. */
    PLACEHOLDER,
    /** Words written for people, such as "Enter your password", or a regular expression. */
    ORDINARY_TEXT,
    /** Could be a real credential. */
    POSSIBLE_SECRET;

    private static final Pattern REFERENCE_TEXT = Pattern.compile(
            "[$#]\\{|\\{\\{|^\\$\\(|^\\$[A-Z_][A-Z0-9_]*$|^%[A-Za-z_][A-Za-z0-9_]*%$|^!\\w|^@\\w+\\("
            + "|getenv\\(|process\\.env\\b|os\\.environ|^(?:env|vault|secret):");

    private static final Pattern PLACEHOLDER_TEXT = Pattern.compile(
            "^<.*>$|^\\[.*]$|^(?:your|enter|insert|replace)[-_ ]?|[-_](?:goes[-_])?here$"
            + "|example|placeholder|dummy|sample|fake|redacted|\\btodo\\b"
            + "|^(?:null|none|nil|true|false|undefined|empty|string)$");

    /** Notation that appears in regular expressions but hardly ever in passwords. */
    private static final Pattern REGULAR_EXPRESSION = Pattern.compile("\\(\\?[:<=!i]|\\[\\^");

    /** Unicode escapes for accented letters, and {0}, which is filled in when shown. */
    private static final Pattern MESSAGE_CODE =
            Pattern.compile("\\\\u[0-9A-Fa-f]{4}|\\{\\d\\}");
    /** Chinese, Japanese and Korean text, written directly or as codes. It uses no spaces. */
    private static final Pattern EAST_ASIAN_TEXT =
            Pattern.compile("[\\u2E80-\\uD7FF]|\\\\u[3-9A-Da-d][0-9A-Fa-f]{3}");

    public static ValueKind of(String value) {
        if (REFERENCE_TEXT.matcher(value).find()) {
            return REFERENCE;
        }
        String lowerCase = value.toLowerCase(Locale.ROOT);
        if (PLACEHOLDER_TEXT.matcher(lowerCase).find() || isOneRepeatedCharacter(lowerCase)) {
            return PLACEHOLDER;
        }
        if (REGULAR_EXPRESSION.matcher(value).find() || EAST_ASIAN_TEXT.matcher(value).find()) {
            return ORDINARY_TEXT;
        }
        // The digits inside codes are not part of the visible text.
        String text = MESSAGE_CODE.matcher(value).replaceAll("");
        boolean hasSpace = text.chars().anyMatch(Character::isWhitespace);
        boolean hasDigit = text.chars().anyMatch(Character::isDigit);
        return hasSpace && !hasDigit ? ORDINARY_TEXT : POSSIBLE_SECRET;
    }

    /** Matches masks such as "xxxx" and "****". */
    private static boolean isOneRepeatedCharacter(String value) {
        return value.chars().distinct().count() == 1;
    }
}
