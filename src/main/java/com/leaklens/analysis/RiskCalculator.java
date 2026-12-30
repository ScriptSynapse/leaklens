package com.leaklens.analysis;

import java.util.ArrayList;
import java.util.List;

import com.leaklens.model.CredentialType;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.RiskFactor;

/** Turns the evidence about a finding into an explained score from 0 to 100. */
public class RiskCalculator {

    /** Name of the factor that explains why something was reported. */
    public static final String CONFIDENCE = "Detection confidence";

    private static final int MAXIMUM_CONFIDENCE = 25;

    private static final int MAXIMUM_EXPOSURE = 15;
    private static final int PLAIN_TEXT = 5;
    private static final int VERSION_CONTROL = 5;
    private static final int REPEATED = 5;

    private static final int MAXIMUM_EVIDENCE = 10;
    private static final int CONNECTION_NEARBY = 4;
    private static final int KNOWN_FORMAT = 3;
    private static final int RANDOM_VALUE = 3;

    public RiskAssessment assess(CredentialType type, ContextAssessment context,
            ExposureContext exposure) {
        return new RiskAssessment(List.of(
                new RiskFactor("Credential type and potential impact", type.impact(),
                        CredentialType.MAXIMUM_IMPACT, type.displayName()),
                confidence(context),
                new RiskFactor("File context", context.fileContext().riskPoints(),
                        FileContext.MAXIMUM_POINTS, context.fileContext().displayName()),
                exposure(exposure),
                evidence(type, context)));
    }

    private static RiskFactor confidence(ContextAssessment context) {
        int points = Math.round(context.confidence() * MAXIMUM_CONFIDENCE / 100f);
        return new RiskFactor(CONFIDENCE, points, MAXIMUM_CONFIDENCE,
                context.confidence() + "% confident: " + String.join("; ", context.reasons()));
    }

    private static RiskFactor exposure(ExposureContext exposure) {
        int points = PLAIN_TEXT;
        List<String> reasons = new ArrayList<>(List.of("stored as readable text"));
        if (exposure.versionControlled()) {
            points += VERSION_CONTROL;
            reasons.add("project uses Git, so it may be in the history");
        }
        if (exposure.occurrences() > 1) {
            points += REPEATED;
            reasons.add("found in " + exposure.occurrences() + " places");
        }
        return new RiskFactor("Exposure context", points, MAXIMUM_EXPOSURE, String.join("; ", reasons));
    }

    private static RiskFactor evidence(CredentialType type, ContextAssessment context) {
        int points = 0;
        List<String> reasons = new ArrayList<>();
        if (context.connectionNearby()) {
            points += CONNECTION_NEARBY;
            reasons.add("connection or login details nearby");
        }
        if (context.knownFormat()) {
            points += KNOWN_FORMAT;
            reasons.add("recognised credential format");
        }
        // Randomness is the only reason a high-entropy string was reported, so it is not
        // counted again as extra evidence.
        if (context.looksRandom() && type != CredentialType.HIGH_ENTROPY_STRING) {
            points += RANDOM_VALUE;
            reasons.add("value looks randomly generated");
        }
        return new RiskFactor("Additional evidence", points, MAXIMUM_EVIDENCE,
                reasons.isEmpty() ? "none" : String.join("; ", reasons));
    }
}
