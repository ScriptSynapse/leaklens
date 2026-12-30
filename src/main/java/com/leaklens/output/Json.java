package com.leaklens.output;

import java.util.Collection;
import java.util.Iterator;
import java.util.Map;

/**
 * Writes JSON. The caller builds it from maps with text as keys, collections, text, whole numbers
 * and booleans. Maps are written in their own order, so they need one that is always the same.
 */
final class Json {

    private static final String INDENT = "  ";

    private Json() {
    }

    static String write(Object value) {
        StringBuilder text = new StringBuilder();
        write(text, value, "\n");
        return text.append('\n').toString();
    }

    private static void write(StringBuilder text, Object value, String lineBreak) {
        switch (value) {
            case Map<?, ?> map -> writeAll(text, map.entrySet(), "{}", lineBreak);
            case Collection<?> items -> writeAll(text, items, "[]", lineBreak);
            case Map.Entry<?, ?> entry -> {
                writeText(text, (String) entry.getKey());
                text.append(": ");
                write(text, entry.getValue(), lineBreak);
            }
            case String string -> writeText(text, string);
            case Integer number -> text.append(number.intValue());
            case Boolean bool -> text.append(bool.booleanValue());
            default -> throw new IllegalArgumentException("Not supported: " + value.getClass());
        }
    }

    private static void writeAll(StringBuilder text, Collection<?> items, String brackets,
            String lineBreak) {
        if (items.isEmpty()) {
            text.append(brackets);
            return;
        }
        text.append(brackets.charAt(0));
        Iterator<?> iterator = items.iterator();
        while (iterator.hasNext()) {
            text.append(lineBreak).append(INDENT);
            write(text, iterator.next(), lineBreak + INDENT);
            if (iterator.hasNext()) {
                text.append(',');
            }
        }
        text.append(lineBreak).append(brackets.charAt(1));
    }

    /**
     * Characters that control a terminal or hide text are written as codes. So is the second of
     * two "#", because a report can be printed to a log, see {@link BuildLog}.
     */
    private static void writeText(StringBuilder text, String string) {
        text.append('"');
        string.codePoints().forEach(character -> {
            switch (character) {
                case '#' -> text.append(text.charAt(text.length() - 1) == '#' ? "\\u0023" : "#");
                case '"' -> text.append("\\\"");
                case '\\' -> text.append("\\\\");
                case '\n' -> text.append("\\n");
                case '\t' -> text.append("\\t");
                default -> {
                    if (Character.getType(character) == Character.SURROGATE) {
                        text.append("\\ufffd"); // Half a character is not valid in UTF-8.
                    } else if (isHidden(character)) {
                        for (char part : Character.toChars(character)) {
                            text.append(String.format("\\u%04x", (int) part));
                        }
                    } else {
                        text.appendCodePoint(character);
                    }
                }
            }
        });
        text.append('"');
    }

    private static boolean isHidden(int character) {
        return switch (Character.getType(character)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR,
                    Character.PARAGRAPH_SEPARATOR, Character.UNASSIGNED -> true;
            default -> false;
        };
    }
}
