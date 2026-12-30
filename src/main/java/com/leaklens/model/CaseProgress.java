package com.leaklens.model;

import java.util.List;
import java.util.Optional;

/**
 * Where a case stands. This is always worked out from its events, so it cannot disagree with
 * them.
 *
 * <p>Rotation, the current files and the Git history are separate facts. The first is only ever
 * stated by the user, and the other two are only ever established by an investigation.
 *
 * @param rotation     the last thing the user said about rotation, if anything
 * @param current      result of the latest check of the current files
 * @param history      result of the latest check of the Git history
 * @param checkedAfter whether that check was made after the rotation was stated
 * @param started      whether the user started working on it
 * @param ending       how the case was closed or dismissed, if it was
 */
public record CaseProgress(Optional<CaseEventKind> rotation, Optional<CheckResult> current,
        Optional<CheckResult> history, boolean checkedAfter, boolean started,
        Optional<CaseEventKind> ending) {

    public static CaseProgress of(List<CaseEvent> events) {
        Optional<CaseEventKind> rotation = Optional.empty();
        Optional<CheckResult> current = Optional.empty();
        Optional<CheckResult> history = Optional.empty();
        Optional<CaseEventKind> ending = Optional.empty();
        boolean checkedAfter = false;
        boolean started = false;
        for (CaseEvent event : events) {
            switch (event.kind()) {
                case CHECKED -> {
                    current = event.current();
                    history = event.history();
                    checkedAfter = rotation.equals(Optional.of(CaseEventKind.ROTATION_ATTESTED));
                }
                case INVESTIGATING -> started = true;
                case ROTATION_REQUESTED -> rotation = Optional.of(event.kind());
                case ROTATION_ATTESTED -> {
                    rotation = Optional.of(event.kind());
                    checkedAfter = false;
                }
                case ROTATION_WITHDRAWN -> {
                    rotation = Optional.empty();
                    started = true;
                }
                case CLOSED, DISMISSED -> ending = Optional.of(event.kind());
                case REOPENED -> ending = Optional.empty();
                case OPENED, NOTE -> { }
            }
        }
        return new CaseProgress(rotation, current, history, checkedAfter, started, ending);
    }

    public CaseState state() {
        if (ending.isPresent()) {
            return CaseState.CLOSED;
        }
        if (!rotationAttested()) {
            return rotation.isPresent() ? CaseState.ROTATION_REQUESTED
                    : started ? CaseState.INVESTIGATING : CaseState.DETECTED;
        }
        if (!checkedAfter || !isAbsent(current)) {
            return CaseState.ROTATION_ATTESTED;
        }
        return switch (history.orElse(CheckResult.INCONCLUSIVE)) {
            case ABSENT -> CaseState.HISTORY_CLEANUP_VERIFIED;
            case PRESENT -> CaseState.HISTORY_CLEANUP_REQUIRED;
            case INCONCLUSIVE -> CaseState.CURRENT_ABSENCE_VERIFIED;
        };
    }

    /** Names the state, and says what a closed case left behind. */
    public String describe() {
        if (ending.equals(Optional.of(CaseEventKind.DISMISSED))) {
            return "Dismissed";
        }
        if (ending.isEmpty() || isAbsent(history)) {
            return state().displayName();
        }
        return history.equals(Optional.of(CheckResult.PRESENT))
                ? "Closed, history remains" : "Closed, history not verified";
    }

    public boolean isOpen() {
        return ending.isEmpty();
    }

    public boolean rotationAttested() {
        return rotation.equals(Optional.of(CaseEventKind.ROTATION_ATTESTED));
    }

    /** Whether closing needs a reason, because the history was not shown to be clean. */
    public boolean needsReasonToClose() {
        return !isAbsent(history);
    }

    /** Explains what is missing before the case can be closed, or is empty if nothing is. */
    public Optional<String> whatPreventsClosing() {
        if (!isOpen()) {
            return Optional.of("The case is already closed.");
        }
        if (!rotationAttested()) {
            return Optional.of("First state that the credential was rotated. Removing it from "
                    + "the code does not make the old value useless.");
        }
        if (!checkedAfter) {
            return Optional.of("Investigate the project again. The last check is older than your "
                    + "statement about the rotation.");
        }
        if (!isAbsent(current)) {
            return Optional.of(current.equals(Optional.of(CheckResult.PRESENT))
                    ? "The current files still contain the credential."
                    : "It could not be verified that the current files are clean.");
        }
        return Optional.empty();
    }

    /** Whether the user can take this step now. */
    public boolean allows(CaseEventKind step) {
        return switch (step) {
            case NOTE -> true;
            case INVESTIGATING -> state() == CaseState.DETECTED;
            case ROTATION_REQUESTED -> isOpen() && rotation.isEmpty();
            case ROTATION_ATTESTED -> isOpen() && !rotationAttested();
            case ROTATION_WITHDRAWN -> isOpen() && rotationAttested();
            case CLOSED -> whatPreventsClosing().isEmpty();
            case DISMISSED -> isOpen();
            case REOPENED -> !isOpen();
            case OPENED, CHECKED -> false;
        };
    }

    private static boolean isAbsent(Optional<CheckResult> result) {
        return result.equals(Optional.of(CheckResult.ABSENT));
    }
}
