package com.leaklens.detection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;

import org.junit.jupiter.api.Test;

import com.leaklens.model.SourceFile;
import com.leaklens.scanner.SourceText;

class AssignmentParserTest {

    private static final String[] PARTS = {"\"", "'", "`", "=", ":", ">", "=>", ":=", " ", "  ",
        "\t", " ".repeat(10), " ".repeat(11), "\n", "\r", "\r\n", "(", "{", "[", ",", "password",
        "a.b", "x", "$", "-", "name = \"", "\"name\": '", "(\"name\", \"", "name=>`", "value\"", "value'",
        "String", "\u2028", "\u0085", "é"};

    /** The parser only tries the patterns in some lines. That must not lose a single match. */
    @Test
    void findsTheSameAsThePatternsInTheWholeText() {
        Random random = new Random(1);
        int found = 0;
        for (int i = 0; i < 30_000; i++) {
            StringBuilder text = new StringBuilder();
            for (int j = random.nextInt(40); j >= 0; j--) {
                text.append(PARTS[random.nextInt(PARTS.length)]);
            }
            List<Assignment> expected = searchEverywhere(text.toString());
            assertEquals(expected, new AssignmentParser().parse(new SourceText(
                    new SourceFile(Path.of("a.java"), "a.java", "java", text.length()),
                    text.toString())), () -> "for the text: " + text);
            found += expected.size();
        }
        assertTrue(found > 10_000, "the texts have enough matches: " + found);
    }

    private static List<Assignment> searchEverywhere(String text) {
        List<Assignment> assignments = new ArrayList<>();
        Matcher quoted = AssignmentParser.QUOTED.matcher(text);
        int position = 0;
        while (quoted.find(position)) {
            int group = quoted.group(2) != null ? 2 : quoted.group(3) != null ? 3 : 4;
            assignments.add(new Assignment(quoted.group(1), quoted.group(group),
                    quoted.start(group)));
            position = quoted.start(group) - 1;
        }
        Matcher pair = AssignmentParser.PAIR.matcher(text);
        while (pair.find()) {
            assignments.add(new Assignment(pair.group(1), pair.group(2), pair.start(2)));
        }
        return assignments;
    }
}
