package com.leaklens.analysis;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Turns a secret into a fingerprint that identifies it without revealing it.
 *
 * <p>A plain SHA-256 hash would not be enough. Anyone with the database could hash common
 * passwords and compare the results. HMAC mixes in a secret key, so guesses cannot be checked
 * without that key.
 */
public class Fingerprinter {

    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    public Fingerprinter(byte[] key) {
        this.key = new SecretKeySpec(key, ALGORITHM);
    }

    /** Returns 64 hexadecimal characters. The same value and key always give the same result. */
    public String fingerprint(String value) {
        try {
            // Mac objects cannot be shared between threads, so each call creates its own.
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Java must always provide " + ALGORITHM, e);
        }
    }
}
