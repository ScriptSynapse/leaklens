package com.leaklens.model;

import java.util.Optional;

/**
 * A case with the evidence for it.
 *
 * @param exposureCase the case
 * @param latest       the newest investigation of its project, without the evidence about other
 *                     credentials
 * @param timeline     the credential in the newest investigation that found it
 * @param radius       how far it spread, according to that timeline
 * @param stillFound   whether that is also the newest investigation of all
 */
public record CaseFile(ExposureCase exposureCase, Optional<SavedInvestigation> latest,
        Optional<ExposureTimeline> timeline, Optional<BlastRadius> radius, boolean stillFound) {
}
