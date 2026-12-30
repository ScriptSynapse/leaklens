package com.leaklens.model;

import java.util.Optional;

/**
 * A case with the evidence for it.
 *
 * @param exposureCase the case
 * @param latest       the newest investigation of its project
 * @param evidence     the newest investigation that found the credential
 * @param timeline     the credential in that investigation
 * @param radius       how far it spread, according to that timeline
 * @param stillFound   whether that is also the newest investigation of all
 */
public record CaseFile(ExposureCase exposureCase, Optional<SavedInvestigation> latest,
        Optional<SavedInvestigation> evidence, Optional<ExposureTimeline> timeline, Optional<BlastRadius> radius, boolean stillFound) {
}
