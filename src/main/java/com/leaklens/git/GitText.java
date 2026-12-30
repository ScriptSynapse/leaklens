package com.leaklens.git;

import java.nio.charset.StandardCharsets;

/** Makes text from a repository safe to show. Anyone who can create a commit can choose it. */
public final class GitText {

    private static final int MAXIMUM_LENGTH = 1_000;

    private GitText() {
    }

    /** Turns the bytes of a name into readable text. */
    public static String decode(String bytes) {
        return clean(decodeFully(bytes));
    }

    /** For decisions, which need the whole name. It is not safe to show. */
    public static String decodeFully(String bytes) {
        return new String(bytes.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    /**
     * Replaces characters that are invisible, break a line or reverse the reading direction.
     * They could make one name look like another.
     */
    public static String clean(String text) {
        StringBuilder result = new StringBuilder();
        text.codePoints().limit(MAXIMUM_LENGTH).forEach(character -> {
            int type = Character.getType(character);
            boolean hidden = type == Character.CONTROL || type == Character.FORMAT
                    || type == Character.SURROGATE || type == Character.LINE_SEPARATOR
                    || type == Character.PARAGRAPH_SEPARATOR || type == Character.UNASSIGNED;
            result.appendCodePoint(hidden ? 0xFFFD : character);
        });
        if (text.codePointCount(0, text.length()) > MAXIMUM_LENGTH) {
            result.append("..."); // Shows that something is missing.
        }
        return result.toString();
    }
}
