package com.leaklens.controller;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

/** Opens files and folders outside LEAKLENS. */
final class ExternalFiles {

    private ExternalFiles() {
    }

    /** Opens a file with the program Windows uses for it, or a folder in File Explorer. */
    static Path open(Path path) throws IOException {
        if (Files.notExists(path)) {
            throw new NoSuchFileException(path.toString());
        }
        Desktop.getDesktop().open(path.toFile());
        return path;
    }
}
