package com.leaklens.analysis;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.leaklens.model.Finding;

/** Scores the exposures of one scan together, and lists them by their risk. */
public class FindingBuilder {

    private final RiskCalculator riskCalculator = new RiskCalculator();

    /**
     * @param exposures         everything that one scan found
     * @param versionControlled whether the project uses Git
     */
    public List<Finding> build(List<Exposure> exposures, boolean versionControlled) {
        // Equal fingerprints mean the same secret, so counting them finds repeated secrets.
        Map<String, Integer> occurrences = new HashMap<>();
        for (Exposure exposure : exposures) {
            occurrences.merge(exposure.fingerprint(), 1, Integer::sum);
        }
        return exposures.stream()
                .map(exposure -> new Finding(exposure.type(), exposure.relativePath(),
                        exposure.lineNumber(), exposure.context().confidence(),
                        exposure.maskedPreview(),
                        riskCalculator.assess(exposure.type(), exposure.context(),
                                new ExposureContext(occurrences.get(exposure.fingerprint()),
                                        versionControlled)),
                        exposure.fingerprint(), exposure.place()))
                .sorted(Comparator.comparingInt(Finding::getRiskScore).reversed()
                        .thenComparing(Finding::getRelativePath)
                        .thenComparingInt(Finding::getLineNumber))
                .toList();
    }
}
