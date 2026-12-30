package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.SyntheticSecrets;
import com.leaklens.analysis.Fingerprinter;
import com.leaklens.detection.DetectionEngine;
import com.leaklens.exception.SecretInNoteException;
import com.leaklens.model.CredentialType;
import com.leaklens.model.Finding;
import com.leaklens.model.RiskAssessment;
import com.leaklens.model.RiskFactor;

class NoteGuardTest {

    private static final String SECRET = "maple-Tram:77!";

    private final Fingerprinter fingerprinter = new Fingerprinter(new byte[] {1, 2, 3});
    private final NoteGuard guard = new NoteGuard(DetectionEngine.createDefault(), fingerprinter);
    private final Finding finding = new Finding(CredentialType.PASSWORD, "a.yml", 1, 80,
            Finding.MASK,
            new RiskAssessment(List.of(new RiskFactor("Test", 50, 100, "test"))),
            fingerprinter.fingerprint(SECRET));

    @ParameterizedTest
    @ValueSource(strings = {"S", "the old value was S", "It was \"S\".", "(S)", "changed S, today",
        "password=S", "S!!", "first line\nS\nlast line"})
    void refusesTheDetectedSecretItself(String note) {
        SecretInNoteException problem = assertThrows(SecretInNoteException.class,
                () -> guard.check(note.replace("S", SECRET), Set.of(finding.getFingerprint())));

        assertFalse((problem.getMessage() + problem.suggestion()).contains(SECRET));
    }

    @Test
    void findsASimpleSecretInsideAnAssignment() {
        Finding simple = new Finding(CredentialType.PASSWORD, "a.yml", 1, 80,
                Finding.MASK, finding.getRisk(),
                fingerprinter.fingerprint("sunflower"));

        assertThrows(SecretInNoteException.class, () -> guard.check("password=sunflower", Set.of(simple.getFingerprint())));
    }

    @Test
    void findsASecretThatContainsSpaces() {
        Finding phrase = new Finding(CredentialType.PASSWORD, "a.yml", 1, 80,
                Finding.MASK, finding.getRisk(),
                fingerprinter.fingerprint("nine quiet rivers 4"));

        assertThrows(SecretInNoteException.class,
                () -> guard.check("It was: nine quiet rivers 4 (old)", Set.of(phrase.getFingerprint())));
    }

    /** The slowest possible note consists of symbols only. */
    @Test
    void checksALongNoteQuickly() {
        assertTimeout(Duration.ofSeconds(10), () -> guard.check("- ".repeat(2_500), Set.of(finding.getFingerprint())));
    }

    @Test
    void refusesOtherValuesWithAKnownFormat() {
        for (String secret : List.of(SyntheticSecrets.GITHUB_TOKEN, SyntheticSecrets.AWS_ACCESS_KEY,
                SyntheticSecrets.jwt(), SyntheticSecrets.privateKey("one"))) {
            assertThrows(SecretInNoteException.class, () -> guard.check("new: " + secret, Set.of(finding.getFingerprint())));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Password changed on 3 May, see ticket OPS-1423.",
        "password: rotated by the platform team", "https://wiki.internal/secrets?id=42"})
    void acceptsOrdinaryNotes(String note) {
        assertDoesNotThrow(() -> guard.check(note, Set.of(finding.getFingerprint())));
    }
}
