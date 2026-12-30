package com.leaklens.model;

import static com.leaklens.model.CaseEventKind.CLOSED;
import static com.leaklens.model.CaseEventKind.DISMISSED;
import static com.leaklens.model.CaseEventKind.INVESTIGATING;
import static com.leaklens.model.CaseEventKind.REOPENED;
import static com.leaklens.model.CaseEventKind.ROTATION_ATTESTED;
import static com.leaklens.model.CaseEventKind.ROTATION_REQUESTED;
import static com.leaklens.model.CaseEventKind.ROTATION_WITHDRAWN;
import static com.leaklens.model.CheckResult.ABSENT;
import static com.leaklens.model.CheckResult.INCONCLUSIVE;
import static com.leaklens.model.CheckResult.PRESENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

class CaseProgressTest {

    private static final CaseEvent FOUND = check(PRESENT, PRESENT);

    @Test
    void goesThroughEveryState() {
        assertEquals(CaseState.DETECTED, after(FOUND).state());
        assertEquals(CaseState.INVESTIGATING, after(FOUND, step(INVESTIGATING)).state());
        assertEquals(CaseState.ROTATION_REQUESTED, after(FOUND, step(ROTATION_REQUESTED)).state());
        assertEquals(CaseState.ROTATION_ATTESTED, after(FOUND, step(ROTATION_ATTESTED)).state());
        assertEquals(CaseState.CURRENT_ABSENCE_VERIFIED,
                after(step(ROTATION_ATTESTED), check(ABSENT, INCONCLUSIVE)).state());
        assertEquals(CaseState.HISTORY_CLEANUP_REQUIRED,
                after(step(ROTATION_ATTESTED), check(ABSENT, PRESENT)).state());
        assertEquals(CaseState.HISTORY_CLEANUP_VERIFIED,
                after(step(ROTATION_ATTESTED), check(ABSENT, ABSENT)).state());
        assertEquals(CaseState.CLOSED, after(step(CLOSED)).state());
    }

    /** Removing a value from the code does not stop anyone who copied it. */
    @Test
    void neverSkipsRotation() {
        CaseProgress removed = after(FOUND, check(ABSENT, ABSENT));

        assertEquals(CaseState.DETECTED, removed.state());
        assertFalse(removed.allows(CLOSED));
        assertTrue(removed.whatPreventsClosing().orElseThrow().contains("rotated"));
    }

    @Test
    void needsACheckAfterTheRotation() {
        CaseProgress old = after(check(ABSENT, ABSENT), step(ROTATION_ATTESTED));
        assertEquals(CaseState.ROTATION_ATTESTED, old.state());
        assertFalse(old.allows(CLOSED));

        assertTrue(after(check(ABSENT, ABSENT), step(ROTATION_ATTESTED), check(ABSENT, ABSENT))
                .allows(CLOSED));
    }

    @Test
    void neverClosesWithoutProofForTheCurrentFiles() {
        for (CheckResult current : new CheckResult[] {PRESENT, INCONCLUSIVE}) {
            CaseProgress progress = after(step(ROTATION_ATTESTED), check(current, ABSENT));
            assertEquals(CaseState.ROTATION_ATTESTED, progress.state());
            assertFalse(progress.allows(CLOSED));
        }
    }

    @Test
    void saysWhatAClosedCaseLeftBehind() {
        assertEquals("Closed", closedAfter(ABSENT).describe());
        assertEquals("Closed, history remains", closedAfter(PRESENT).describe());
        assertEquals("Closed, history not verified", closedAfter(INCONCLUSIVE).describe());
        assertEquals("Dismissed", after(FOUND, step(DISMISSED)).describe());
        assertTrue(after(step(ROTATION_ATTESTED), check(ABSENT, PRESENT)).needsReasonToClose());
    }

    @Test
    void canBeCorrected() {
        assertEquals(CaseState.INVESTIGATING,
                after(FOUND, step(ROTATION_ATTESTED), step(ROTATION_WITHDRAWN)).state());
        CaseProgress reopened = after(FOUND, step(DISMISSED), step(REOPENED));
        assertTrue(reopened.isOpen());
        assertFalse(reopened.allows(REOPENED));
        assertFalse(after(step(DISMISSED)).allows(ROTATION_ATTESTED));
    }

    private static CaseProgress closedAfter(CheckResult history) {
        return after(step(ROTATION_ATTESTED), check(ABSENT, history), step(CLOSED));
    }

    private static CaseProgress after(CaseEvent... events) {
        return CaseProgress.of(Arrays.asList(events));
    }

    private static CaseEvent step(CaseEventKind kind) {
        return CaseEvent.byUser(kind, "", Instant.EPOCH);
    }

    private static CaseEvent check(CheckResult current, CheckResult history) {
        return CaseEvent.check(current, history, "", Instant.EPOCH);
    }
}
