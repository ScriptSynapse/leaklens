package com.leaklens.scanner;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.Optional;

import com.leaklens.model.SkipReason;

/**
 * Rejects binary files, whatever their extension claims.
 *
 * <p>Text files do not normally contain zero bytes, while binary files usually do near the
 * start. The exception is UTF-16 text, which Windows tools often write. It starts with a
 * two-byte marker and is accepted.
 */
public class BinaryContentRule implements FileRule {

    private static final int SAMPLE_BYTES = 8 * 1024;

    @Override
    public Optional<SkipReason> check(Path file, BasicFileAttributes attributes) throws IOException {
        byte[] sample;
        // NOFOLLOW_LINKS: refuse the file if it was swapped for a link after being listed.
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            sample = input.readNBytes(SAMPLE_BYTES);
        }
        return isBinary(sample)
                ? Optional.of(SkipReason.BINARY_CONTENT)
                : Optional.empty();
    }

    /** Judges a file by its first bytes. Later ones are ignored. */
    public static boolean isBinary(byte[] content) {
        byte[] sample = content.length > SAMPLE_BYTES
                ? Arrays.copyOf(content, SAMPLE_BYTES) : content;
        return !hasUtf16Marker(sample) && containsZeroByte(sample);
    }

    private static boolean hasUtf16Marker(byte[] sample) {
        if (sample.length < 2) {
            return false;
        }
        int marker = (sample[0] & 0xFF) << 8 | (sample[1] & 0xFF);
        return marker == 0xFFFE || marker == 0xFEFF;
    }

    private static boolean containsZeroByte(byte[] sample) {
        for (byte value : sample) {
            if (value == 0) {
                return true;
            }
        }
        return false;
    }
}
