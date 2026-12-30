package com.leaklens.util;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/** Works out a file's type from its name. */
public final class FileTypes {

    /** The types that LEAKLENS has always scanned. Special names never replace one of these. */
    public static final Set<String> COMMON = Set.of("java", "py", "js", "ts", "json", "xml",
            "yaml", "yml", "properties", "env", "config", "txt");

    private static final String ENV = "env";
    private static final String DOCKERFILE = "dockerfile";
    /** The names that ssh-keygen gives to private keys. */
    private static final Set<String> KEY_FILES =
            Set.of("id_rsa", "id_dsa", "id_ecdsa", "id_ed25519");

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
        if (KEY_FILES.contains(name)) {
            return "key";
        }
        int lastDot = name.lastIndexOf('.');
        String extension = lastDot < 0 ? "" : name.substring(lastDot + 1);
        // Dockerfile.release is a Dockerfile, but Dockerfile.yml is a YAML file.
        boolean dockerfile = name.equals(DOCKERFILE) || name.startsWith(DOCKERFILE + ".");
        return dockerfile && !COMMON.contains(extension) ? DOCKERFILE : extension;
    }
}
