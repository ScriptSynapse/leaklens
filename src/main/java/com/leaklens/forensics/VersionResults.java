package com.leaklens.forensics;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the old file versions contain.
 *
 * @param sightings credentials in each version that has any
 * @param unread    hashes of versions that could not be examined
 */
record VersionResults(Map<FileVersion, List<Sighting>> sightings, Set<String> unread) {
}
