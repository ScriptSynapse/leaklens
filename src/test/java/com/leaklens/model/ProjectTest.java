package com.leaklens.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class ProjectTest {

    @Test
    void isNamedAfterItsFolder() {
        assertEquals("shop", Project.fromDirectory(Path.of("work", "shop")).name());
    }

    @Test
    void handlesADriveRootThatHasNoFolderName() {
        Path driveRoot = Path.of("").toAbsolutePath().getRoot();

        assertFalse(Project.fromDirectory(driveRoot).name().isBlank());
    }

    @Test
    void rejectsABlankName() {
        assertThrows(IllegalArgumentException.class, () -> new Project(" ", Path.of("shop")));
    }
}
