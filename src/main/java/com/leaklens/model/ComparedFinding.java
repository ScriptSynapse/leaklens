package com.leaklens.model;

/**
 * A finding with what happened to it between two scans.
 *
 * @param change what happened
 * @param item   the finding, from the later scan unless it is no longer detected
 */
public record ComparedFinding(ScanChange change, ScannedFinding item) {
}
