package com.leaklens.model;

/** Reasons why part of a project was not examined. Each one rules out proving an absence. */
public enum HistoryGap {

    SHALLOW("The clone is shallow, so older commits are missing"),
    TOO_MANY_COMMITS("Only the newest commits were read"),
    MISSING_COMMIT("A branch or tag points to something that is missing or damaged"),
    MISSING_FILE("A file version is missing or damaged"),
    FILE_TOO_LARGE("A file version is larger than the size limit"),
    TOO_MUCH_DATA("The limit for the amount of data was reached"),
    OUT_OF_TIME("The time limit was reached"),
    CURRENT_FILE_NOT_READ("A current file is too large or could not be read");

    private final String description;

    HistoryGap(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}
