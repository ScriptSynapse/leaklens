package com.leaklens;

import javafx.application.Application;

/**
 * Program entry point.
 *
 * <p>This class deliberately does not extend {@link Application}. When the main class
 * does extend it, the Java launcher insists on finding JavaFX as named modules, and
 * starting the program from an IDE fails with "JavaFX runtime components are missing".
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        Application.launch(LeakLensApp.class, args);
    }
}
