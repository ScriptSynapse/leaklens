package com.leaklens;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Copies the invented projects in {@code src/test/resources/projects} for use in tests. */
public final class SyntheticProjects {

    private static final Path SOURCE = Path.of("src", "test", "resources", "projects");

    /** Values that must not be stored in this repository. See {@link SyntheticSecrets}. */
    private static final Map<String, String> SECRETS = Map.of(
            "%STRIPE_KEY%", SyntheticSecrets.STRIPE_KEY,
            "%AWS_ACCESS_KEY%", SyntheticSecrets.AWS_ACCESS_KEY,
            "%GOOGLE_KEY%", SyntheticSecrets.GOOGLE_KEY,
            "%RANDOM_TEXT%", SyntheticSecrets.RANDOM_TEXT,
            "%PRIVATE_KEY%", SyntheticSecrets.privateKey("deploy"));

    private SyntheticProjects() {
    }

    /** Copies a project into a folder, fills in the missing credentials and returns the copy. */
    public static Path copy(String name, Path parent) throws IOException {
        Path source = SOURCE.resolve(name);
        Path target = parent.resolve(name);
        try (Stream<Path> files = Files.walk(source)) {
            files.filter(Files::isRegularFile)
                    .forEach(file -> copyFile(file, target.resolve(source.relativize(file))));
        }
        return target;
    }

    /** Every credential in the online shop, to check that none of them is ever shown. */
    public static List<String> onlineShopSecrets() {
        return List.of(SyntheticSecrets.STRIPE_KEY, SyntheticSecrets.AWS_ACCESS_KEY,
                SyntheticSecrets.GOOGLE_KEY, SyntheticSecrets.RANDOM_TEXT, "copper-Lantern-58",
                "maple-Tram-77", "velvet-Harbor-31", "quiet-Meadow-12", "test1234");
    }

    private static void copyFile(Path from, Path to) {
        try {
            String content = Files.readString(from);
            for (Map.Entry<String, String> secret : SECRETS.entrySet()) {
                content = content.replace(secret.getKey(), secret.getValue());
            }
            Files.createDirectories(to.getParent());
            Files.writeString(to, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
