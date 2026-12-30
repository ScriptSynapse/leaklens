package com.leaklens.project;

import java.util.List;
import java.util.Map;

import com.leaklens.model.Finding;
import com.leaklens.model.Severity;

/**
 * What the configuration changed about a result. Every report shows this, because a project can
 * bring a configuration of its own.
 *
 * @param present    whether there was a configuration
 * @param severities severity that replaces the calculated one, by the identifier of the rule
 * @param suppressed findings that are not counted, because someone gave a reason
 * @param baseline   what became of the findings that existed before, which are not counted
 * @param notices    what should be changed in the configuration, without any text from it
 */
public record ConfigEffect(boolean present, Map<String, Severity> severities,
        List<Finding> suppressed, BaselineMatch baseline, List<String> notices) {

    public static final ConfigEffect NONE =
            new ConfigEffect(false, Map.of(), List.of(), BaselineMatch.NONE,
                    List.of());

    public ConfigEffect {
        severities = Map.copyOf(severities);
        suppressed = List.copyOf(suppressed);
        notices = List.copyOf(notices);
    }

    /** Number of findings that are not counted, because they are old. */
    public int inBaseline() {
        return baseline.existing().size();
    }
}
