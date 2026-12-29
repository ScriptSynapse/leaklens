package com.leaklens.model;

/**
 * One part of a risk score.
 *
 * @param name        factor shown to the user
 * @param points      points given
 * @param maximum     most points this factor can give
 * @param explanation why these points were given; never contains the detected value
 */
public record RiskFactor(String name, int points, int maximum, String explanation) {

    public RiskFactor {
        if (points < 0 || points > maximum) {
            throw new IllegalArgumentException(
                    name + " must be from 0 to " + maximum + ", but was " + points);
        }
    }
}
