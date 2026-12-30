package com.leaklens.project;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.leaklens.model.Coverage;
import com.leaklens.model.Finding;
import com.leaklens.model.Severity;

/**
 * What a check of a project found.
 *
 * @param findings potential credentials, most severe first
 * @param coverage what was examined, without which "no findings" says nothing
 * @param rules    what each rule looks for, by its identifier
 * @param config   what the configuration of the project changed
 */
public record CheckReport(List<Finding> findings, Coverage coverage,
        SortedMap<String, String> rules, ConfigEffect config) {

    public CheckReport {
        findings = List.copyOf(findings);
        rules = Collections.unmodifiableSortedMap(new TreeMap<>(rules));
    }

    /** For a check without a configuration. */
    public CheckReport(List<Finding> findings, Coverage coverage, SortedMap<String, String> rules) {
        this(findings, coverage, rules, ConfigEffect.NONE);
    }

    /** The severity from the configuration if there is one, and otherwise the calculated one. */
    public Severity severityOf(Finding finding) {
        return config.severities().getOrDefault(finding.getPlace().ruleId(), finding.getSeverity());
    }

    /** Returns the findings that are at least this severe. */
    public List<Finding> findingsFrom(Severity threshold) {
        return findings.stream()
                .filter(finding -> severityOf(finding).compareTo(threshold) <= 0).toList();
    }

    /** Whether everything was examined and nothing was found. An incomplete check is never clean. */
    public boolean isClean() {
        return coverage.isComplete() && findings.isEmpty();
    }

    /**
     * Groups all findings by their credential, also those that are suppressed or in the baseline.
     * Whoever replaces a credential has to know every place where it is used.
     */
    public Map<String, List<Finding>> byCredential() {
        Map<String, List<Finding>> groups = new HashMap<>();
        Stream.of(findings, config.baseline().existing(), config.suppressed())
                .flatMap(List::stream)
                .forEach(finding -> groups.computeIfAbsent(finding.getFingerprint(),
                        key -> new ArrayList<>()).add(finding));
        return groups;
    }
}
