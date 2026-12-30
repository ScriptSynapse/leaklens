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
 * @param inBaseline number of findings that are not counted, because they are old
 * @param notices    what should be changed in the configuration, without any text from it
 */
public record ConfigEffect(boolean present, Map<String, Severity> severities,
        List<Finding> suppressed, int inBaseline, List<String> notices) {

    public static final ConfigEffect NONE =
            new ConfigEffect(false, Map.of(), List.of(), 0, List.of());

    public ConfigEffect {
        severities = Map.copyOf(severities);
        suppressed = List.copyOf(suppressed);
        notices = List.copyOf(notices);
    }
}
