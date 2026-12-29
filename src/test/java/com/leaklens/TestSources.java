package com.leaklens;

import java.nio.file.Path;

import com.leaklens.model.SourceFile;
import com.leaklens.scanner.SourceText;
import com.leaklens.util.FileTypes;

/** Builds in-memory files for tests. */
public final class TestSources {

    private TestSources() {
    }

    public static SourceText source(String relativePath, String content) {
        Path path = Path.of(relativePath);
        return new SourceText(new SourceFile(path, relativePath, FileTypes.extensionOf(path),
                content.length()), content);
    }
}
