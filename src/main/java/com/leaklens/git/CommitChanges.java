package com.leaklens.git;

import java.util.List;

import com.leaklens.model.GitCommit;

/**
 * A commit with the relevant files it changed.
 *
 * @param commit   the commit
 * @param boundary whether earlier history exists but is not available. The changes then list
 *                 every file the commit contains
 * @param changes  files that were added, changed or removed
 */
public record CommitChanges(GitCommit commit, boolean boundary, List<FileChange> changes) {
}
