package com.leaklens.analysis;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.exception.FingerprintKeyException;

class FingerprintTest {

    @TempDir
    private Path folder;

    /** Test case 2 from RFC 4231, the published standard for HMAC-SHA256. */
    @Test
    void matchesThePublishedStandard() {
        Fingerprinter fingerprinter = new Fingerprinter("Jefe".getBytes(StandardCharsets.UTF_8));

        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
                fingerprinter.fingerprint("what do ya want for nothing?"));
    }

    @Test
    void dependsOnTheKey() {
        String first = new Fingerprinter(new byte[] {1}).fingerprint("value");
        String second = new Fingerprinter(new byte[] {2}).fingerprint("value");

        assertNotEquals(first, second);
    }

    @Test
    void createsAKeyOnceAndThenReusesIt() throws Exception {
        Path keyFile = folder.resolve("new-folder").resolve("fingerprint.key");

        byte[] created = new FingerprintKeyStore(keyFile).loadOrCreate();
        byte[] loaded = new FingerprintKeyStore(keyFile).loadOrCreate();

        assertEquals(FingerprintKeyStore.KEY_BYTES, created.length);
        assertArrayEquals(created, loaded);
    }

    @Test
    void refusesADamagedKeyInsteadOfReplacingIt() throws Exception {
        Path keyFile = Files.write(folder.resolve("fingerprint.key"), new byte[] {1, 2, 3});

        assertThrows(FingerprintKeyException.class,
                () -> new FingerprintKeyStore(keyFile).loadOrCreate());
        assertEquals(3, Files.size(keyFile));
    }
}
