package com.leaklens.output;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.leaklens.analysis.RiskCalculator;
import com.leaklens.model.Finding;
import com.leaklens.model.RiskFactor;

/** Details that several formats write in the same way. */
final class Names {

    private Names() {
    }

    /** Turns DATABASE_PASSWORD into "database-password", which must not change between versions. */
    static String of(Enum<?> constant) {
        return constant.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /** Says why the finding was reported. */
    static String reason(Finding finding) {
        return finding.getRisk().factors().stream()
                .filter(factor -> factor.name().equals(RiskCalculator.CONFIDENCE))
                .map(RiskFactor::explanation).findFirst().orElse("");
    }

    /**
     * Gives each credential a number, so that the same one in several places can be recognised.
     * Its fingerprint is not written, because it means nothing outside this check.
     */
    static Map<String, Integer> numberCredentials(List<Finding> findings) {
        Map<String, Integer> numbers = new LinkedHashMap<>();
        for (Finding finding : findings) {
            numbers.putIfAbsent(finding.getFingerprint(), numbers.size() + 1);
        }
        return numbers;
    }
}
