package com.leaklens.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.leaklens.exception.InvalidDirectoryException;

class DirectoryValidatorTest {

    private final DirectoryValidator validator = new DirectoryValidator();

    @TempDir
    private Path folder;

    @Test
    void acceptsAnExistingFolder() throws Exception {
        assertEquals(folder.toRealPath(), validator.validate(" " + folder + " "));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "bad\0path"})
    void rejectsInvalidText(String input) {
        InvalidDirectoryException error =
                assertThrows(InvalidDirectoryException.class, () -> validator.validate(input));

        assertFalse(error.suggestion().isBlank());
    }

    @Test
    void rejectsAMissingFolder() {
        assertThrows(InvalidDirectoryException.class,
                () -> validator.validate(folder.resolve("missing")));
    }

    @Test
    void rejectsAFile() throws Exception {
        Path file = Files.writeString(folder.resolve("notes.txt"), "text");

        assertThrows(InvalidDirectoryException.class, () -> validator.validate(file));
    }
}
