package com.leaklens.util;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Saves text files. */
public final class TextFiles {

    private TextFiles() {
    }

    /** Replaces the file in one step, so that nobody ever reads half of it. */
    public static void replace(Path file, String text) throws IOException {
        Path part = Files.createTempFile(file.getParent(), ".leaklens", ".tmp");
        try {
            // A new file instead of the temporary one, whose permissions are stricter than usual.
            Files.delete(part);
            Files.writeString(part, text);
            try {
                Files.move(part, file, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(part);
        }
    }
}
