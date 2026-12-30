package com.leaklens.detection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.leaklens.model.CredentialType;
import com.leaklens.scanner.SourceText;

/** Recognises random-looking values that no other rule can identify. */
public class HighEntropyRule extends AssignmentRule {

    private static final Pattern QUOTED_TOKEN =
            Pattern.compile("[\"'`]([A-Za-z0-9+/_=-]{20,200}+)[\"'`]");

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
        Matcher matcher = QUOTED_TOKEN.matcher(source.content());
        while (matcher.find()) {
            if (examined.add(matcher.start(1)) && !Entropy.isHex(matcher.group(1))) {
                addIfRandom(candidates, new Assignment("", matcher.group(1), matcher.start(1)));
            }
        }
        return candidates;
    }

    private void addIfRandom(List<Candidate> candidates, Assignment assignment) {
        if (Entropy.looksRandom(assignment.value())) {
            candidates.add(new Candidate(id(), CredentialType.HIGH_ENTROPY_STRING,
                    assignment.name(), assignment.value(), assignment.start(), assignment.end(),
                    baseConfidence(), false));
        }
    }
}
