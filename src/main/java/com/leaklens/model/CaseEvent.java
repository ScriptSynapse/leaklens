package com.leaklens.model;

import java.time.Instant;
import java.util.Optional;

/**
 * One step in the history of a case.
 *
 * @param kind      what happened
 * @param byUser    whether the user stated it. Otherwise an investigation established it
 * @param current   what a check found in the current files
 * @param history   what a check found in the Git history
 * @param detail    an explanation, or the user's note
 * @param createdAt when it was recorded
 */
public record CaseEvent(CaseEventKind kind, boolean byUser, Optional<CheckResult> current,
        Optional<CheckResult> history, String detail, Instant createdAt) {

    /** Something the user did or stated. */
    public static CaseEvent byUser(CaseEventKind kind, String detail, Instant createdAt) {
        return new CaseEvent(kind, true, Optional.empty(), Optional.empty(), detail, createdAt);
    }

    /** Something an investigation led to, other than a check. */
    public static CaseEvent automatic(CaseEventKind kind, String detail, Instant createdAt) {
        return new CaseEvent(kind, false, Optional.empty(), Optional.empty(), detail, createdAt);
    }

    public static CaseEvent check(CheckResult current, CheckResult history, String detail,
            Instant createdAt) {
        return new CaseEvent(CaseEventKind.CHECKED, false, Optional.of(current),
                Optional.of(history), detail, createdAt);
    }
}
