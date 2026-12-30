package com.leaklens.scanner;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;

import com.leaklens.model.SourceFile;

/** Reads discovered files as text. */
public class SourceReader {

    private final int maximumBytes;

    public SourceReader(long maximumBytes) {
        this.maximumBytes = (int) Math.min(maximumBytes, Integer.MAX_VALUE - 16);
    }

    /** @throws IOException if the file cannot be read or has grown past the size limit */
    public SourceText read(SourceFile file) throws IOException {
        return decode(file, readBytes(file));
    }

    /** @throws IOException if the file cannot be read or has grown past the size limit */
    public byte[] readBytes(SourceFile file) throws IOException {
        byte[] bytes;
        try (InputStream input = Files.newInputStream(file.path(), LinkOption.NOFOLLOW_LINKS)) {
            // One extra byte is enough to notice that the file grew after discovery.
            bytes = input.readNBytes(maximumBytes + 1);
        }
        if (bytes.length > maximumBytes) {
            throw new IOException("File is larger than the size limit");
        }
        return bytes;
    }

    /** Turns the contents of a file into text, wherever they were read from. */
    public static SourceText decode(SourceFile file, byte[] bytes) {
        return new SourceText(file, decode(bytes));
    }

    /** Uses the marker at the start of the file if there is one, and UTF-8 otherwise. */
    private static String decode(byte[] bytes) {
        if (startsWith(bytes, 0xEF, 0xBB, 0xBF)) {
            return decode(bytes, 3, StandardCharsets.UTF_8);
        }
        if (startsWith(bytes, 0xFF, 0xFE)) {
            return decode(bytes, 2, StandardCharsets.UTF_16LE);
        }
        if (startsWith(bytes, 0xFE, 0xFF)) {
            return decode(bytes, 2, StandardCharsets.UTF_16BE);
        }
        return decode(bytes, 0, StandardCharsets.UTF_8);
    }

    /** Invalid bytes become a replacement character instead of causing an error. */
    private static String decode(byte[] bytes, int offset, Charset charset) {
        return new String(bytes, offset, bytes.length - offset, charset);
    }

    private static boolean startsWith(byte[] bytes, int... marker) {
        if (bytes.length < marker.length) {
            return false;
        }
        for (int i = 0; i < marker.length; i++) {
            if ((bytes[i] & 0xFF) != marker[i]) {
                return false;
            }
        }
        return true;
    }
}
