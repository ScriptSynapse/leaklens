package com.leaklens.util;

import java.nio.file.Path;
import java.util.Locale;

/** Works out a file's type from its name. */
public final class FileTypes {

    private static final String ENV = "env";

    private FileTypes() {
    }

    /**
     * Returns the lower-case extension without its dot, or an empty string if there is none.
     *
     * <p>Variants such as {@code .env.local} and {@code .env.production} count as "env",
     * because they hold the same kind of settings as {@code .env}.
     */
    public static String extensionOf(Path file) {
        return extensionOf(file.getFileName().toString());
    }

    /** Does the same for a name from Git, which may not be a valid file name in Windows. */
    public static String extensionOf(String fileName) {
        // Locale.ROOT avoids surprises such as Turkish, where "I" does not become "i".
        String name = fileName.toLowerCase(Locale.ROOT);
        if (name.startsWith(".env.")) {
            return ENV;
        }
        int lastDot = name.lastIndexOf('.');
        return lastDot < 0 ? "" : name.substring(lastDot + 1);
    }
}
