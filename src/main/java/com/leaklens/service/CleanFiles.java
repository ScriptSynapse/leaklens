package com.leaklens.service;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Remembers which files had nothing that looks like a credential, so that the next scan only has
 * to search the others.
 *
 * <p>Every file is still read. It is recognised by a keyed hash of its contents, its type, the
 * rules and this exact program, so a change of any of them means that it is searched again. Files
 * with a finding or a dismissed match are never remembered.
 *
 * <p>Several threads can use an object at once, but only for one scan.
 */
public final class CleanFiles {

    private static final byte[] HEADER = "LEAKLENS clean files 1\n".getBytes(StandardCharsets.US_ASCII);
    private static final String ALGORITHM = "HmacSHA256";
    private static final int HASH_BYTES = 32;
    /** Enough for two million files. */
    private static final long MAXIMUM_BYTES = 64L * 1024 * 1024;

    private final byte[] program;
    private final byte[] key;
    private final Set<ByteBuffer> earlier;
    private final Set<ByteBuffer> current = ConcurrentHashMap.newKeySet();
    private final AtomicInteger reused = new AtomicInteger();

    private CleanFiles(byte[] program, byte[] key, Set<ByteBuffer> earlier) {
        this.program = program;
        this.key = key;
        this.earlier = earlier;
    }

    /**
     * Remembers nothing yet.
     *
     * @return nothing if this program cannot be recognised again after an update
     */
    public static Optional<CleanFiles> empty() {
        byte[] key = new byte[HASH_BYTES];
        new SecureRandom().nextBytes(key);
        return Program.HASH.map(program -> new CleanFiles(program, key, Set.of()));
    }

    /** Reads what an earlier scan saved. A file that is missing or damaged is the same as none. */
    public static Optional<CleanFiles> read(Path file) {
        try {
            if (Files.size(file) > MAXIMUM_BYTES) {
                return empty();
            }
            ByteBuffer content = ByteBuffer.wrap(Files.readAllBytes(file));
            byte[] header = new byte[HEADER.length];
            byte[] key = new byte[HASH_BYTES];
            if (content.remaining() < header.length + key.length
                    || (content.remaining() - header.length) % HASH_BYTES != 0) {
                return empty();
            }
            content.get(header);
            if (!MessageDigest.isEqual(header, HEADER)) {
                return empty();
            }
            content.get(key);
            Set<ByteBuffer> hashes = new HashSet<>();
            while (content.hasRemaining()) {
                byte[] hash = new byte[HASH_BYTES];
                content.get(hash);
                hashes.add(ByteBuffer.wrap(hash));
            }
            return Program.HASH.map(program -> new CleanFiles(program, key, hashes));
        } catch (IOException e) {
            return empty();
        }
    }

    /** Returns the contents of the file for {@link #read}. It only has what the last scan saw. */
    public byte[] toBytes() {
        List<ByteBuffer> hashes = current.stream().sorted()
                .limit(MAXIMUM_BYTES / HASH_BYTES - 2).toList();
        ByteBuffer content = ByteBuffer.allocate(HEADER.length + HASH_BYTES
                + hashes.size() * HASH_BYTES);
        content.put(HEADER).put(key);
        hashes.forEach(hash -> content.put(hash.duplicate()));
        return content.array();
    }

    /** Returns what the last scan saw, for the next one in the same program. */
    public CleanFiles forNextScan() {
        return new CleanFiles(program, key, Set.copyOf(current));
    }

    /** Number of files that did not have to be searched. */
    public int reused() {
        return reused.get();
    }

    /**
     * Returns the keyed hash of everything that decides what a search finds.
     *
     * @param rules identifies the rules, including those of the project
     */
    ByteBuffer identify(String rules, String extension, byte[] content) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            mac.update(program);
            for (String part : List.of(rules, extension)) {
                byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
                // With its length, two different pairs can never look the same.
                mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
                mac.update(bytes);
            }
            return ByteBuffer.wrap(mac.doFinal(content));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Every Java installation has " + ALGORITHM, e);
        }
    }

    /** Whether an earlier scan found nothing in the same contents. */
    boolean isClean(ByteBuffer hash) {
        if (!earlier.contains(hash)) {
            return false;
        }
        current.add(hash);
        reused.incrementAndGet();
        return true;
    }

    void add(ByteBuffer hash) {
        current.add(hash);
    }

    /** Recognises this exact program, because a version number can stay the same in development. */
    private static final class Program {

        private static final Optional<byte[]> HASH = hash();

        private static Optional<byte[]> hash() {
            try {
                CodeSource source = CleanFiles.class.getProtectionDomain().getCodeSource();
                if (source == null || source.getLocation() == null) {
                    return Optional.empty();
                }
                Path location = Path.of(source.getLocation().toURI());
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                // The search for patterns is a part of Java.
                digest.update(Runtime.version().toString().getBytes(StandardCharsets.UTF_8));
                // One .jar file, or a folder of classes during development.
                try (Stream<Path> files = Files.walk(location)) {
                    for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                        digest.update(ByteBuffer.allocate(Long.BYTES).putLong(Files.size(file)).array());
                        digest.update(Files.readAllBytes(file));
                    }
                }
                return Optional.of(digest.digest());
            } catch (IOException | GeneralSecurityException | URISyntaxException
                    | RuntimeException e) {
                return Optional.empty();
            }
        }
    }
}
