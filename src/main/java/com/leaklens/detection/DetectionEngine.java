package com.leaklens.detection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.leaklens.model.CredentialType;
import com.leaklens.scanner.SourceText;

/** Runs every rule on a file and keeps the best match for each piece of text. */
public class DetectionEngine {

    private final List<DetectionRule> rules;
    /** Kept apart from the others, so that each file is parsed once for all of them. */
    private final List<AssignmentRule> assignmentRules;
    /** Kept apart, because rules from a project must never hide what the others find. */
    private final List<CustomRule> customRules;
    private final AssignmentParser parser = new AssignmentParser();

    public DetectionEngine(List<DetectionRule> rules) {
        this(rules, List.of());
    }

    private DetectionEngine(List<DetectionRule> rules, List<CustomRule> customRules) {
        this.customRules = List.copyOf(customRules);
        this.rules = rules.stream().filter(rule -> !(rule instanceof AssignmentRule)).toList();
        this.assignmentRules = rules.stream()
                .filter(AssignmentRule.class::isInstance).map(AssignmentRule.class::cast).toList();
    }

    /** Creates an engine with every built-in rule. */
    public static DetectionEngine createDefault() {
        return createDefault(List.of());
    }

    /** Adds the rules of a project to the built-in ones. */
    public static DetectionEngine createDefault(List<CustomRule> customRules) {
        PatternCatalog catalog = PatternCatalog.loadDefault();
        List<DetectionRule> rules = new ArrayList<>(catalog.createFormatRules());
        rules.add(new JwtRule());
        rules.add(new PrivateKeyRule());
        rules.add(new NamedValueRule(catalog.createSensitiveNames()));
        rules.add(new HighEntropyRule());
        return new DetectionEngine(rules, customRules);
    }

    /** Returns a text that is only the same for engines whose own rules are the same. */
    public String identity() {
        return customRules.stream().map(CustomRule::definition).collect(Collectors.joining("\n"));
    }

    /** Returns what each rule finds, by the identifier of the rule. */
    public SortedMap<String, String> descriptions() {
        SortedMap<String, String> descriptions = new TreeMap<>();
        rules.forEach(rule -> descriptions.put(rule.id(), rule.description()));
        assignmentRules.forEach(rule -> descriptions.put(rule.id(), rule.description()));
        customRules.forEach(rule -> descriptions.put(rule.id(), rule.description()));
        return descriptions;
    }

    /** A named value, whether or not it looks like a credential. */
    @FunctionalInterface
    public interface ValueVisitor {
        void visit(String value, int position);
    }

    /** Visits every value that a file gives a name. They are as sensitive as candidates. */
    public void visitValues(SourceText source, ValueVisitor visitor) {
        for (Assignment assignment : parser.parse(source)) {
            visitor.visit(assignment.value(), assignment.start());
        }
    }

    /**
     * Returns the matches in the order in which they start. They only overlap if a rule of the
     * project is involved.
     */
    public List<Candidate> detect(SourceText source) {
        List<Candidate> matches = new ArrayList<>();
        for (DetectionRule rule : rules) {
            // Each rule class supplies its own detect method; this loop treats them all alike.
            matches.addAll(rule.detect(source));
        }
        List<Assignment> assignments = List.of();
        if (!assignmentRules.isEmpty()) {
            assignments = parser.parse(source);
            for (AssignmentRule rule : assignmentRules) {
                matches.addAll(rule.examine(source, assignments));
            }
        }
        return addPlaces(source, addCustomMatches(source, removeOverlaps(matches)), assignments);
    }

    /**
     * Adds what the rules of the project find. Such a match only takes the place of a built-in
     * one if it is the same value and at least as serious. Otherwise both are reported, because
     * a careless or malicious rule could make a finding disappear.
     */
    private List<Candidate> addCustomMatches(SourceText source, List<Candidate> builtIn) {
        List<Candidate> custom = new ArrayList<>();
        customRules.forEach(rule -> custom.addAll(rule.detect(source)));
        if (custom.isEmpty()) {
            return builtIn;
        }
        TreeMap<Integer, Candidate> byStart = new TreeMap<>();
        removeOverlaps(custom).forEach(match -> byStart.put(match.start(), match));
        List<Candidate> all = new ArrayList<>(byStart.values());
        for (Candidate match : builtIn) {
            Candidate other = byStart.get(match.start());
            if (other == null || !canReplace(other, match)) {
                all.add(match);
            }
        }
        all.sort(Comparator.comparingInt(Candidate::start).thenComparingInt(Candidate::end)
                .thenComparing(Candidate::ruleId));
        return all;
    }

    private static boolean canReplace(Candidate custom, Candidate builtIn) {
        return custom.end() == builtIn.end()
                && custom.baseConfidence() >= builtIn.baseConfidence()
                && custom.type().impact() >= builtIn.type().impact()
                // Their values are not judged like others, so the new match could be dismissed.
                && builtIn.type() != CredentialType.PRIVATE_KEY
                && builtIn.type() != CredentialType.JWT;
    }

    /**
     * A known format is recognised without looking at its name, so the name is added here. A
     * password inside an address belongs to the name of the address.
     */
    private static List<Candidate> addPlaces(SourceText source, List<Candidate> matches,
            List<Assignment> assignments) {
        if (matches.isEmpty()) {
            return matches; // The usual case, so nothing else is worked out.
        }
        TreeMap<Integer, Assignment> byStart = new TreeMap<>();
        for (Assignment assignment : assignments) {
            // Several syntaxes can match the same value. The longest one contains all others.
            byStart.merge(assignment.start(), assignment,
                    (first, second) -> second.end() > first.end() ? second : first);
        }
        YamlParents parents = YamlParents.of(source);
        List<Candidate> placed = new ArrayList<>();
        for (Candidate match : matches) {
            String name = match.variableName();
            var before = byStart.floorEntry(match.start());
            if (name.isEmpty() && before != null && match.start() < before.getValue().end()) {
                name = before.getValue().name();
            }
            placed.add(match.at(parents.pathAt(match.start()) + name));
        }
        return placed;
    }

    /**
     * One secret often matches several rules. Sorting by position means each match only has to
     * be compared with the previous one, which stays fast even with thousands of matches.
     */
    private static List<Candidate> removeOverlaps(List<Candidate> matches) {
        matches.sort(Comparator.comparingInt(Candidate::start));
        List<Candidate> kept = new ArrayList<>();
        for (Candidate match : matches) {
            if (kept.isEmpty() || match.start() >= kept.getLast().end()) {
                kept.add(match);
            } else if (match.baseConfidence() > kept.getLast().baseConfidence()) {
                kept.set(kept.size() - 1, match);
            }
        }
        return kept;
    }
}
