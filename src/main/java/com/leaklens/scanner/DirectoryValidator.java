package com.leaklens.scanner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import com.leaklens.exception.InvalidDirectoryException;

/** Checks that a folder can be scanned before any work starts. */
public class DirectoryValidator {

    /** Validates a location typed by the user. */
    public Path validate(String directory) throws InvalidDirectoryException {
        if (directory == null || directory.isBlank()) {
            throw new InvalidDirectoryException("No folder was selected.");
        }
        try {
            return validate(Path.of(directory.strip()));
        } catch (InvalidPathException e) {
            throw new InvalidDirectoryException("This is not a valid folder path: " + directory, e);
        }
    }

    /** Returns the folder's real location, with any links in its path resolved. */
    public Path validate(Path directory) throws InvalidDirectoryException {
        if (!Files.exists(directory)) {
            throw new InvalidDirectoryException("The folder does not exist: " + directory);
        }
        if (!Files.isDirectory(directory)) {
            throw new InvalidDirectoryException("This is a file, not a folder: " + directory);
        }
        if (!Files.isReadable(directory)) {
            throw new InvalidDirectoryException("The folder cannot be read: " + directory);
        }
        try {
            return directory.toRealPath();
        } catch (IOException e) {
            throw new InvalidDirectoryException("The folder cannot be opened: " + directory, e);
        }
    }
}
