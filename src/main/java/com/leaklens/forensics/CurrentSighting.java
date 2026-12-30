package com.leaklens.forensics;

/**
 * A credential in a file on disk.
 *
 * @param riskScore score of the finding, or 0 if only its value gave it away
 */
record CurrentSighting(String path, Sighting sighting, int riskScore) {
}
