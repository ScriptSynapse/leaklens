package com.leaklens.forensics;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.leaklens.analysis.Exposure;

/**
 * What the old file versions contain.
 *
 * @param exposures credentials in each version that has any
 * @param unread    hashes of versions that could not be examined
 */
record VersionResults(Map<FileVersion, List<Exposure>> exposures, Set<String> unread) {
}
