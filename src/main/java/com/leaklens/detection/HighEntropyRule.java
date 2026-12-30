package com.leaklens.detection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.leaklens.model.CredentialType;
import com.leaklens.scanner.SourceText;

/** Recognises random-looking values that no other rule can identify. */
public class HighEntropyRule extends AssignmentRule {

    private static final int SHORTEST = 20;
    private static final int LONGEST = 200;

    public HighEntropyRule() {
        super("high-entropy", 30);
    }

    @Override
    public String description() {
        return "Value that looks randomly generated";
    }

    @Override
    protected List<Candidate> examine(SourceText source, List<Assignment> assignments) {
        List<Candidate> candidates = new ArrayList<>();
        Set<Integer> examined = new HashSet<>();
        for (Assignment assignment : assignments) {
            examined.add(assignment.start());
            addIfRandom(candidates, assignment);
        }
        // Then values without a name, such as the argument in connect("..."). Hexadecimal is
        // left out here, because without a name it cannot be told apart from a checksum.
        String content = source.content();
        int position = 0;
        while (position < content.length()) {
            if (!isQuote(content.charAt(position))) {
                position++;
                continue;
            }
            int start = position + 1;
            int end = start;
            while (end < content.length() && isTokenCharacter(content.charAt(end))) {
                end++;
            }
            position = end; // This can be the opening quote of the next value.
            if (end - start >= SHORTEST && end - start <= LONGEST && end < content.length()
                    && isQuote(content.charAt(end))) {
                position++;
                String value = content.substring(start, end);
                if (examined.add(start) && !Entropy.isHex(value)) {
                    addIfRandom(candidates, new Assignment("", value, start));
                }
            }
        }
        return candidates;
    }

    private static boolean isQuote(char character) {
        return character == '"' || character == '\'' || character == '`';
    }

    private static boolean isTokenCharacter(char character) {
        return character >= 'a' && character <= 'z' || character >= 'A' && character <= 'Z'
                || character >= '0' && character <= '9' || "+/_=-".indexOf(character) >= 0;
    }

    private void addIfRandom(List<Candidate> candidates, Assignment assignment) {
        if (Entropy.looksRandom(assignment.value())) {
            candidates.add(new Candidate(id(), CredentialType.HIGH_ENTROPY_STRING,
                    assignment.name(), assignment.value(), assignment.start(), assignment.end(),
                    baseConfidence(), false));
        }
    }
}
