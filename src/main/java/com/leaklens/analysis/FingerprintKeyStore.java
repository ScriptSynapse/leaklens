package com.leaklens.analysis;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.security.SecureRandom;
import java.util.List;

import com.leaklens.exception.FingerprintKeyException;
import com.leaklens.exception.HistoryUnusableException;

/**
 * Keeps the secret key for fingerprints in a file on this computer.
 *
 * <p>The key must stay the same between scans, or earlier findings are no longer recognised.
 * It is kept outside the database, so a shared or copied database does not reveal which
 * passwords it was made from.
 */
public class FingerprintKeyStore {

    static final int KEY_BYTES = 32;

    private final Path keyFile;

    public FingerprintKeyStore(Path keyFile) {
        this.keyFile = keyFile;
    }

    /**
     * Returns the saved key.
     *
     * @param mayCreate whether a missing key may be replaced by a new one, which is only right
     *                  if nothing was saved with it yet
     */
    public byte[] load(boolean mayCreate) throws FingerprintKeyException,
            HistoryUnusableException {
        try {
            if (Files.notExists(keyFile)) {
                if (!mayCreate) {
                    throw new HistoryUnusableException("The key that belongs to your scan history "
                            + "is missing: " + keyFile);
                }
                create();
            }
            byte[] key = Files.readAllBytes(keyFile);
            if (key.length != KEY_BYTES) {
                throw new HistoryUnusableException("The key that belongs to your scan history is "
                        + "damaged: " + keyFile);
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
            restrict();
        } catch (FileAlreadyExistsException e) {
            // Another copy of LEAKLENS created it first, so that key will be used.
        }
    }

    /**
     * Lets only this user open the file, even if its folder allows more people. The usual folder
     * already does. The user must be listed there by name, because a wrong guess would lock the
     * user out of the key.
     */
    private void restrict() throws IOException {
        AclFileAttributeView view = Files.getFileAttributeView(keyFile,
                AclFileAttributeView.class);
        if (view == null) {
            return; // Only Windows has these permissions.
        }
        try {
            UserPrincipal user = keyFile.getFileSystem().getUserPrincipalLookupService()
                    .lookupPrincipalByName(System.getProperty("user.name"));
            List<AclEntry> own = view.getAcl().stream()
                    .filter(entry -> entry.type() == AclEntryType.ALLOW
                            && entry.principal().equals(user)
                            && entry.permissions().contains(AclEntryPermission.READ_DATA)
                            && entry.permissions().contains(AclEntryPermission.WRITE_ACL))
                    .toList();
            if (!own.isEmpty()) {
                view.setAcl(own);
            }
        } catch (UserPrincipalNotFoundException e) {
            // The permissions of the folder still apply.
        }
    }
}
