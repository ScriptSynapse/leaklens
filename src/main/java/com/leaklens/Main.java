package com.leaklens;

import javax.swing.JOptionPane;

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
        try {
            Application.launch(LeakLensApp.class, args);
        } catch (RuntimeException e) {
            e.printStackTrace();
            // An installed copy has no console, and JavaFX may be what failed.
            JOptionPane.showMessageDialog(null, "LEAKLENS could not start.\n"
                    + "Restart the computer or install LEAKLENS again. Your scan history is kept.",
                    "LEAKLENS", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }
}
