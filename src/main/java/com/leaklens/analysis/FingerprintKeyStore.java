package com.leaklens.analysis;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;

import com.leaklens.exception.FingerprintKeyException;

/**
 * Keeps the secret key for fingerprints in a file on this computer.
 *
 * <p>The key must stay the same between scans, or earlier findings are no longer recognised.
 * It belongs in the user's home folder, separate from scanned projects and exported reports.
 */
public class FingerprintKeyStore {

    static final int KEY_BYTES = 32;

    private final Path keyFile;

    public FingerprintKeyStore(Path keyFile) {
        this.keyFile = keyFile;
    }

    /** The key file used by the application. */
    public static FingerprintKeyStore inUserHome() {
        return new FingerprintKeyStore(
                Path.of(System.getProperty("user.home"), ".leaklens", "fingerprint.key"));
    }

    /** Returns the saved key, creating one the first time. */
    public byte[] loadOrCreate() throws FingerprintKeyException {
        try {
            if (Files.notExists(keyFile)) {
                create();
            }
            byte[] key = Files.readAllBytes(keyFile);
            if (key.length != KEY_BYTES) {
                throw new FingerprintKeyException("The fingerprint key file is damaged: " + keyFile);
            }
            return key;
        } catch (IOException e) {
            throw new FingerprintKeyException("The fingerprint key cannot be used: " + keyFile, e);
        }
    }

    private void create() throws IOException {
        byte[] key = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(key);
        Files.createDirectories(keyFile.toAbsolutePath().getParent());
        try {
            // CREATE_NEW never overwrites, so an existing key cannot be lost.
            Files.write(keyFile, key, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException e) {
            // Another copy of LEAKLENS created it first, so that key will be used.
        }
    }
}
