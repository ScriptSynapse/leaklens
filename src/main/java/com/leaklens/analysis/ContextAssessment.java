package com.leaklens.analysis;

import java.util.List;

/**
 * What the surroundings of a candidate reveal. Contains no part of the detected value.
 *
 * @param confidence        likelihood that this is a real credential, from 0 to 100
 * @param reasons           why the confidence has this value, in plain words
 * @param fileContext       role of the file
 * @param knownFormat       whether the value has a recognised credential format
 * @param looksRandom       whether the value looks generated rather than typed
 * @param connectionNearby  whether a host, user or login is mentioned close by
 */
public record ContextAssessment(int confidence, List<String> reasons, FileContext fileContext,
        boolean knownFormat, boolean looksRandom, boolean connectionNearby) {

    public ContextAssessment {
        reasons = List.copyOf(reasons);
    }
}
