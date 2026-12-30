package com.leaklens.model;

/**
 * An investigation stored in the database.
 *
 * @param id            database key
 * @param investigation the investigation itself
 */
public record SavedInvestigation(long id, Investigation investigation) {
}
