package com.leaklens.git;

import java.util.List;
import java.util.Map;

import com.leaklens.model.GitRef;
import com.leaklens.model.HistoryGap;

/**
 * Every commit that can be reached from a branch, tag or other name.
 *
 * @param commits oldest first, so that each one comes after all of its parents
 * @param refs    names, now pointing directly to a commit
 * @param gaps    what could not be read, and how often
 */
public record CommitHistory(List<CommitChanges> commits, List<GitRef> refs,
        Map<HistoryGap, Integer> gaps) {
}
