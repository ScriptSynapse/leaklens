package com.leaklens.analysis;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.exception.HistoryUnusableException;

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

        byte[] created = new FingerprintKeyStore(keyFile).load(true);
        byte[] loaded = new FingerprintKeyStore(keyFile).load(true);

        assertEquals(FingerprintKeyStore.KEY_BYTES, created.length);
        assertArrayEquals(created, loaded);
    }

    @Test
    void refusesADamagedKeyInsteadOfReplacingIt() throws Exception {
        Path keyFile = Files.write(folder.resolve("fingerprint.key"), new byte[] {1, 2, 3});

        assertThrows(HistoryUnusableException.class,
                () -> new FingerprintKeyStore(keyFile).load(true));
        assertEquals(3, Files.size(keyFile));
    }

    @Test
    void neverReplacesAMissingKeyThatIsStillNeeded() {
        Path keyFile = folder.resolve("fingerprint.key");

        assertThrows(HistoryUnusableException.class,
                () -> new FingerprintKeyStore(keyFile).load(false));
        assertTrue(Files.notExists(keyFile));
    }

    @Test
    void letsOnlyTheUserOpenTheKey() throws Exception {
        Path keyFile = folder.resolve("fingerprint.key");
        var view = Files.getFileAttributeView(folder, AclFileAttributeView.class);
        assumeTrue(view != null, "only Windows has these permissions");
        var service = folder.getFileSystem().getUserPrincipalLookupService();
        // The user is listed by name, as in the usual folder, and so is somebody else.
        List<AclEntry> shared = new ArrayList<>(view.getAcl());
        for (String name : List.of(System.getProperty("user.name"), "")) {
            shared.add(AclEntry.newBuilder().setType(AclEntryType.ALLOW)
                    .setPrincipal(name.isEmpty() ? everyone(service)
                            : service.lookupPrincipalByName(name))
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                    .setFlags(AclEntryFlag.FILE_INHERIT).build());
        }
        view.setAcl(shared);

        byte[] key = new FingerprintKeyStore(keyFile).load(true);

        Set<UserPrincipal> allowed = Files.getFileAttributeView(keyFile,
                AclFileAttributeView.class).getAcl().stream().map(AclEntry::principal)
                .collect(Collectors.toSet());
        assertEquals(Set.of(service.lookupPrincipalByName(System.getProperty("user.name"))),
                allowed);
        assertArrayEquals(key, new FingerprintKeyStore(keyFile).load(false));
    }

    /** The name depends on the language of Windows. */
    private static UserPrincipal everyone(UserPrincipalLookupService service) throws IOException {
        for (String name : List.of("Everyone", "Jeder", "Todos", "Tout le monde")) {
            try {
                return service.lookupPrincipalByName(name);
            } catch (UserPrincipalNotFoundException e) {
                // Another language.
            }
        }
        return service.lookupPrincipalByName("BUILTIN\\Users");
    }
}
