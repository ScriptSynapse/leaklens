package com.leaklens.model;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * What is known about the exposures of one project.
 *
 * @param project the project
 * @param latest  its newest investigation
 * @param cases   one case for each credential
 * @param radii   how far the credentials spread that the newest investigation found, by case id
 */
public record ProjectExposures(SavedProject project, Optional<SavedInvestigation> latest,
        List<ExposureCase> cases, Map<Long, BlastRadius> radii) {

    public ProjectExposures {
        cases = List.copyOf(cases);
        radii = Map.copyOf(radii);
    }

    public long count(Predicate<CaseProgress> condition) {
        return cases.stream().map(ExposureCase::progress).filter(condition).count();
    }
}
