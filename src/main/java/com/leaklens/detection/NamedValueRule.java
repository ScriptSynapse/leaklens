package com.leaklens.detection;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.leaklens.model.CredentialType;
import com.leaklens.scanner.SourceText;

/** Recognises credentials by the name they are assigned to, such as DB_PASSWORD. */
public class NamedValueRule extends DetectionRule {

    private static final int MINIMUM_LENGTH = 4;

    private final AssignmentParser parser = new AssignmentParser();
    private final SensitiveNames names;

    public NamedValueRule(SensitiveNames names) {
        super("named-value", 60);
        this.names = names;
    }

    @Override
    public List<Candidate> detect(SourceText source) {
        List<Candidate> candidates = new ArrayList<>();
        YamlParents parents = YamlParents.of(source);
        for (Assignment assignment : parser.parse(source)) {
            if (assignment.value().length() >= MINIMUM_LENGTH) {
                classify(assignment, parents).ifPresent(type -> candidates.add(
                        new Candidate(type, assignment.name(), assignment.value(),
                                assignment.start(), assignment.end(), baseConfidence(), false)));
            }
        }
        return candidates;
    }

    /**
     * The name itself must suggest a credential. Its YAML parents then only make the type more
     * exact, so "secret" inside "jwt" becomes a JWT signing secret.
     */
    private Optional<CredentialType> classify(Assignment assignment, YamlParents parents) {
        return names.classify(assignment.name()).map(type ->
                names.classify(parents.pathAt(assignment.start()) + assignment.name()).orElse(type));
    }
}
