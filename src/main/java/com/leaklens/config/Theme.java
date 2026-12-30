package com.leaklens.config;

import java.util.Locale;

/** The colours of the interface. */
public enum Theme {

    DARK("Dark"),
    LIGHT("Light");

    private final String displayName;

    Theme(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    /** Text for the settings file. */
    String text() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Reads a theme from the settings file. Settings saved before themes existed have none, and a
     * wrong name is no reason to give up the other settings, so both mean the dark theme.
     */
    static Theme fromText(String text) {
        return LIGHT.text().equals(text.strip()) ? LIGHT : DARK;
    }
}
