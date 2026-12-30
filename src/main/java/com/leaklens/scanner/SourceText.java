package com.leaklens.scanner;

import java.util.Arrays;

import com.leaklens.model.SourceFile;

/** The decoded text of one file. Kept only while that file is being analysed. */
public final class SourceText {

    private final SourceFile file;
    private final String content;
    /** Position in the text where each line begins. */
    private final int[] lineStarts;

    public SourceText(SourceFile file, String content) {
        this.file = file;
        this.content = content;
        this.lineStarts = findLineStarts(content);
    }

    public SourceFile file() {
        return file;
    }

    public String content() {
        return content;
    }

    /** Converts a position in the text to a line number, starting at 1. */
    public int lineNumberAt(int position) {
        int index = Arrays.binarySearch(lineStarts, position);
        // When there is no exact match, the result is -(insertion point) - 1.
        return index >= 0 ? index + 1 : -index - 1;
    }

    /** Returns the place in its line, starting at 1 and counted in Java characters. */
    public int columnAt(int position) {
        return position - lineStarts[lineNumberAt(position) - 1] + 1;
    }

    /** Leaves out the content, so logging this object cannot reveal a secret. */
    @Override
    public String toString() {
        return "SourceText[" + file.relativePath() + "]";
    }

    private static int[] findLineStarts(String content) {
        long lineBreaks = content.chars().filter(character -> character == '\n').count();
        int[] starts = new int[(int) lineBreaks + 1];
        int line = 1;
        for (int i = 0; i < content.length(); i++) {
            if (content.charAt(i) == '\n') {
                starts[line++] = i + 1;
            }
        }
        return starts;
    }
}
