package com.leaklens.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.model.SourceFile;

class SourceReaderTest {

    @TempDir
    private Path folder;

    @Test
    void decodesTheEncodingsWindowsToolsWrite() throws Exception {
        String text = "clé=1";

        assertEquals(text, read(text.getBytes(StandardCharsets.UTF_8)));
        assertEquals(text, read(("\uFEFF" + text).getBytes(StandardCharsets.UTF_8)));
        assertEquals(text, read(("\uFEFF" + text).getBytes(StandardCharsets.UTF_16LE)));
        assertEquals(text, read(("\uFEFF" + text).getBytes(StandardCharsets.UTF_16BE)));
    }

    @Test
    void rejectsAFileThatGrewPastTheLimit() {
        assertThrows(IOException.class, () -> read(new byte[101]));
    }

    @Test
    void convertsPositionsToLineNumbers() {
        SourceText source = new SourceText(file(), "ab\ncd\r\n\nx");

        assertEquals(1, source.lineNumberAt(0));
        assertEquals(1, source.lineNumberAt(2));
        assertEquals(2, source.lineNumberAt(3));
        assertEquals(4, source.lineNumberAt(8));
        assertFalse(source.toString().contains("cd"));
    }

    private String read(byte[] bytes) throws IOException {
        Files.write(file().path(), bytes);
        return new SourceReader(100).read(file()).content();
    }

    private SourceFile file() {
        return new SourceFile(folder.resolve("a.txt"), "a.txt", "txt", 0);
    }
}
