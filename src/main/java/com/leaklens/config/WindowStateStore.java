package com.leaklens.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/**
 * Remembers the window's position between sessions.
 *
 * <p>This has its own file, because it is saved every time LEAKLENS closes and must never put the
 * user's settings at risk. It is only a convenience, so problems with the file are ignored.
 */
public class WindowStateStore {

    private static final String X = "x";
    private static final String Y = "y";
    private static final String WIDTH = "width";
    private static final String HEIGHT = "height";
    private static final String MAXIMIZED = "maximized";

    private final Path file;

    public WindowStateStore(Path file) {
        this.file = file;
    }

    /** Returns the saved position, or nothing if there is none that can be used. */
    public Optional<WindowState> load() {
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            Properties properties = PropertiesFile.read(file);
            return Optional.of(new WindowState(number(properties, X), number(properties, Y),
                    number(properties, WIDTH), number(properties, HEIGHT),
                    Boolean.parseBoolean(properties.getProperty(MAXIMIZED))));
        } catch (IOException | IllegalArgumentException e) {
            return Optional.empty(); // The window opens at its normal size instead.
        }
    }

    public void save(WindowState state) {
        Properties properties = new Properties();
        properties.setProperty(X, String.valueOf(state.x()));
        properties.setProperty(Y, String.valueOf(state.y()));
        properties.setProperty(WIDTH, String.valueOf(state.width()));
        properties.setProperty(HEIGHT, String.valueOf(state.height()));
        properties.setProperty(MAXIMIZED, String.valueOf(state.maximized()));
        try {
            PropertiesFile.write(file, properties, "LEAKLENS window position");
        } catch (IOException e) {
            // The next start uses the normal size.
        }
    }

    private static double number(Properties properties, String name) {
        return Double.parseDouble(properties.getProperty(name, ""));
    }
}
