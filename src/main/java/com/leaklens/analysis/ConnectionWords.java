package com.leaklens.analysis;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Knows where a file mentions a connection or login. The file is searched once and only when
 * needed. Searching around every credential instead would take minutes for a file with thousands.
 */
class ConnectionWords {

    /** How far to look on both sides of a credential, in characters. */
    private static final int NEARBY_CHARACTERS = 200;
    private static final Pattern WORDS = Pattern.compile(
            "(?i)host|user|endpoint|jdbc|login|authoriz|connect|[a-z]://");

    private final String content;
    /** Where each word starts, in ascending order, and where it ends. */
    private int[] starts;
    private int[] ends;

    ConnectionWords(String content) {
        this.content = content;
    }

    /** Looks at the text on both sides, limited so that very long lines stay fast. */
    boolean near(int start, int end) {
        return between(Math.max(0, start - NEARBY_CHARACTERS), start)
                || between(end, Math.min(content.length(), end + NEARBY_CHARACTERS));
    }

    private boolean between(int from, int to) {
        if (starts == null) {
            search();
        }
        int position = Arrays.binarySearch(starts, from);
        int first = position < 0 ? -position - 1 : position;
        for (int i = first; i < starts.length && starts[i] < to; i++) {
            if (ends[i] <= to) {
                return true;
            }
        }
        return false;
    }

    private void search() {
        int[] foundStarts = new int[16];
        int[] foundEnds = new int[16];
        int count = 0;
        Matcher matcher = WORDS.matcher(content);
        // Continues one character later and not after the word, because words can overlap.
        for (int from = 0; matcher.find(from); from = matcher.start() + 1) {
            if (count == foundStarts.length) {
                foundStarts = Arrays.copyOf(foundStarts, count * 2);
                foundEnds = Arrays.copyOf(foundEnds, count * 2);
            }
            foundStarts[count] = matcher.start();
            foundEnds[count++] = matcher.end();
        }
        starts = Arrays.copyOf(foundStarts, count);
        ends = Arrays.copyOf(foundEnds, count);
    }
}
