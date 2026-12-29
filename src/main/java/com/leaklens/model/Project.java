package com.leaklens.model;

import java.nio.file.Path;
import java.util.Objects;

/**
 * A software project selected for scanning.
 *
 * @param name          name shown to the user
 * @param rootDirectory folder that contains the project
 */
public record Project(String name, Path rootDirectory) {

    public Project {
        Objects.requireNonNull(rootDirectory, "rootDirectory");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Project name must not be blank");
        }
        name = name.strip();
    }

    /** Names the project after its folder. */
    public static Project fromDirectory(Path rootDirectory) {
        Path folder = rootDirectory.toAbsolutePath().normalize();
        // A drive root such as C:\ has no folder name, so use the whole path.
        Path folderName = folder.getFileName();
        return new Project(folderName == null ? folder.toString() : folderName.toString(), folder);
    }
}
