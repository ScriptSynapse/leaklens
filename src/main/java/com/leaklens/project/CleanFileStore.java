package com.leaklens.project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

import com.leaklens.service.CleanFiles;

/**
 * Keeps the {@link CleanFiles} of each project in a folder of the user, and never in the project.
 *
 * @param folder where the files are. It does not have to exist yet
 */
public record CleanFileStore(Path folder) {

    private static final String NAME = "leaklens-cli";
    private static final String ENDING = ".clean";
    private static final int NAME_LENGTH = 32;
    private static final Duration KEPT = Duration.ofDays(90);

    /** Returns the usual place, if this computer has one. */
    public static Optional<CleanFileStore> usual(Map<String, String> environment) {
        String home = System.getProperty("user.home", "");
        String[] places = {environment.getOrDefault("LOCALAPPDATA", ""),
            environment.getOrDefault("XDG_CACHE_HOME", ""), home.isBlank() ? "" : home + "/.cache"};
        for (String place : places) {
            try {
                // Otherwise the files could end up in the project that is being scanned.
                if (!place.isBlank() && Path.of(place).isAbsolute()) {
                    return Optional.of(new CleanFileStore(Path.of(place, NAME)));
                }
            } catch (InvalidPathException e) {
                // The next place may be usable.
            }
        }
        return Optional.empty();
    }

    /**
     * @param project real path of the project
     * @return nothing if it cannot be used for this project
     */
    public Optional<CleanFiles> read(Path project) {
        return isInside(project) ? Optional.empty() : CleanFiles.read(fileOf(project));
    }

    /** Saves what the last scan of the project saw, and removes files nobody used for long. */
    public void save(Path project, CleanFiles files) throws IOException {
        Files.createDirectories(folder);
        Path part = Files.createTempFile(folder, NAME, ".tmp");
        try {
            Files.write(part, files.toBytes());
            // In one step, because another scan could be reading the old file.
            Files.move(part, fileOf(project), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(part);
        }
        removeOldFiles();
    }

    private void removeOldFiles() throws IOException {
        FileTime oldest = FileTime.from(Instant.now().minus(KEPT));
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*" + ENDING)) {
            for (Path file : files) {
                // Only names that this class gives, whatever else is in the folder.
                if (file.getFileName().toString().matches("[0-9a-f]{" + NAME_LENGTH + "}\\.clean")
                        && Files.getLastModifiedTime(file).compareTo(oldest) < 0) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    private Path fileOf(Path project) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(project.toString().getBytes(StandardCharsets.UTF_8));
            return folder.resolve(HexFormat.of().formatHex(hash).substring(0, NAME_LENGTH) + ENDING);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java installation has SHA-256", e);
        }
    }

    /** Whether saving would change the project, for example if it is the whole user folder. */
    private boolean isInside(Path project) {
        Path place = folder.toAbsolutePath();
        while (place != null && Files.notExists(place)) {
            place = place.getParent();
        }
        try {
            return place == null || place.toRealPath().startsWith(project);
        } catch (IOException e) {
            return true;
        }
    }
}
